<?php

namespace App\Http\Middleware;

use App\Enums\ApiCode;
use App\Enums\SessionEndReason;
use App\Models\AtmSession;
use App\Models\Card;
use App\Services\Banking\AtmSessionService;
use App\Support\ApiResponse;
use Closure;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;
use Laravel\Sanctum\PersonalAccessToken;
use Symfony\Component\HttpFoundation\Response;

class EnsureAtmSessionIsValid
{
    public function __construct(
        private readonly AtmSessionService $sessionService
    ) {
    }

    public function handle(
        Request $request,
        Closure $next
    ): Response {
        $card = $request->user();

        // Only authenticated bank cards are allowed.
        if (!$card instanceof Card) {
            return ApiResponse::error(
                code: ApiCode::FORBIDDEN,
                message: 'Bank card authentication is required.',
                status: 403
            );
        }

        $token = $card->currentAccessToken();

        // Reject cookie-based authentication and transient tokens.
        if (
            !$request->bearerToken()
            || !$token instanceof PersonalAccessToken
        ) {
            return ApiResponse::error(
                code: ApiCode::UNAUTHENTICATED,
                message: 'A valid bearer token is required.',
                status: 401,
                headers: [
                    'WWW-Authenticate' => 'Bearer',
                ]
            );
        }

        // Verify the banking permission.
        if (!$token->can('atm:access')) {
            return ApiResponse::error(
                code: ApiCode::FORBIDDEN,
                message: 'This token cannot access banking services.',
                status: 403
            );
        }

        $result = DB::transaction(
            function () use ($card, $token) {

                // Serialize session validation with card authentication.
                $lockedCard = Card::query()
                    ->lockForUpdate()
                    ->find($card->id);

                if (!$lockedCard) {
                    return ApiResponse::error(
                        code: ApiCode::SESSION_INVALID,
                        message: 'The banking session is invalid.',
                        status: 403
                    );
                }

                $session = AtmSession::query()
                    ->where('card_id', $lockedCard->id)
                    ->where(
                        'personal_access_token_id',
                        $token->id
                    )
                    ->lockForUpdate()
                    ->first();

                if (!$session) {
                    return ApiResponse::error(
                        code: ApiCode::SESSION_INVALID,
                        message: 'The banking session was not found.',
                        status: 403
                    );
                }

                $session->setRelation(
                    'card',
                    $lockedCard
                );

                $session->load([
                    'card.customer',
                    'atm',
                ]);

                $reason = $this->sessionService
                    ->getInvalidationReason($session);

                if ($reason !== null) {

                    $this->sessionService->terminateSession(
                        $session,
                        $reason
                    );

                    return $this->invalidSessionResponse(
                        $reason
                    );
                }

                // Update activity only for a valid session.
                $session->update([
                    'last_activity_at' => now(),
                ]);

                return $session;
            },
            3
        );

        // Return the error after committing session termination.
        if ($result instanceof Response) {
            return $result;
        }

        // Make the validated session available to controllers.
        $request->attributes->set(
            'atm_session',
            $result
        );

        return $next($request);
    }

    private function invalidSessionResponse(
        SessionEndReason $reason
    ): Response {
        return match ($reason) {

            SessionEndReason::SESSION_EXPIRED =>
                ApiResponse::error(
                    code: ApiCode::SESSION_EXPIRED,
                    message: 'Your banking session has expired.',
                    status: 401
                ),

            SessionEndReason::INACTIVITY_TIMEOUT =>
                ApiResponse::error(
                    code: ApiCode::SESSION_TIMEOUT,
                    message: 'Your session has expired due to inactivity.',
                    status: 401
                ),

            SessionEndReason::SYSTEM_ERROR =>
                ApiResponse::error(
                    code: ApiCode::ATM_UNAVAILABLE,
                    message: 'This ATM terminal is unavailable.',
                    status: 503
                ),

            default =>
                ApiResponse::error(
                    code: ApiCode::SESSION_INVALID,
                    message: 'Your banking session is no longer valid.',
                    status: 403
                ),
        };
    }
}
