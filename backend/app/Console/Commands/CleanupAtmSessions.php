<?php

namespace App\Console\Commands;

use App\Enums\AtmSessionStatus;
use App\Enums\SessionEndReason;
use App\Models\AtmSession;
use App\Models\Card;
use App\Services\Banking\AtmSessionService;
use Illuminate\Console\Command;
use Illuminate\Support\Facades\DB;

class CleanupAtmSessions extends Command
{
    protected $signature = 'smartatm:sessions:cleanup';

    protected $description =
        'Close expired or invalid ATM sessions and revoke their tokens';

    public function handle(
        AtmSessionService $sessionService
    ): int {
        $processed = 0;
        $closed = 0;

        $statistics = [
            SessionEndReason::SESSION_EXPIRED->value => 0,
            SessionEndReason::INACTIVITY_TIMEOUT->value => 0,
            SessionEndReason::SECURITY_VIOLATION->value => 0,
            SessionEndReason::SYSTEM_ERROR->value => 0,
        ];

        AtmSession::query()
            ->where(
                'status',
                AtmSessionStatus::ACTIVE->value
            )
            ->select(['id', 'card_id'])
            ->chunkById(
                100,
                function ($sessions) use (
                    $sessionService,
                    &$processed,
                    &$closed,
                    &$statistics
                ) {
                    foreach ($sessions as $candidate) {
                        $processed++;

                        $reason = DB::transaction(
                            function () use (
                                $candidate,
                                $sessionService
                            ) {
                                // Follow the same locking order
                                // as authentication and middleware.
                                $card = Card::query()
                                    ->lockForUpdate()
                                    ->find($candidate->card_id);

                                $session = AtmSession::query()
                                    ->lockForUpdate()
                                    ->find($candidate->id);

                                // Recheck after acquiring locks.
                                if (
                                    !$session
                                    || $session->status
                                        !== AtmSessionStatus::ACTIVE
                                ) {
                                    return null;
                                }

                                if (!$card) {
                                    $reason =
                                        SessionEndReason::SECURITY_VIOLATION;
                                } else {
                                    $session->setRelation(
                                        'card',
                                        $card
                                    );

                                    $session->load([
                                        'card.customer',
                                        'atm',
                                    ]);

                                    $reason = $sessionService
                                        ->getInvalidationReason(
                                            $session
                                        );
                                }

                                if ($reason === null) {
                                    return null;
                                }

                                $sessionService->terminateSession(
                                    $session,
                                    $reason
                                );

                                return $reason;
                            },
                            3
                        );

                        if ($reason !== null) {
                            $closed++;

                            $statistics[$reason->value] =
                                ($statistics[$reason->value] ?? 0) + 1;
                        }
                    }
                }
            );

        $this->info(
            'SmartATM session cleanup completed.'
        );

        $this->table(
            ['Metric', 'Count'],
            [
                ['Processed sessions', $processed],
                ['Closed sessions', $closed],
                [
                    'Absolute expiration',
                    $statistics[
                        SessionEndReason::SESSION_EXPIRED->value
                    ],
                ],
                [
                    'Inactivity timeout',
                    $statistics[
                        SessionEndReason::INACTIVITY_TIMEOUT->value
                    ],
                ],
                [
                    'Security violations',
                    $statistics[
                        SessionEndReason::SECURITY_VIOLATION->value
                    ],
                ],
                [
                    'System errors',
                    $statistics[
                        SessionEndReason::SYSTEM_ERROR->value
                    ],
                ],
            ]
        );

        return self::SUCCESS;
    }
}
