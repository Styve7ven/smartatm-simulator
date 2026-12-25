<?php

namespace App\Services\Banking;

use App\Enums\AccountStatus;
use App\Models\AtmSession;
use App\Models\Transaction;
use Illuminate\Database\Eloquent\Builder;
use Illuminate\Database\Eloquent\Collection;

final class TransactionHistoryService
{
    public const MAX_TRANSACTIONS = 20;

    /**
     * Return recent movements on accounts currently accessible
     * to the authenticated card, including previous sessions.
     *
     * @return Collection<int, Transaction>
     */
    public function recentFor(
        AtmSession $authenticatedSession
    ): Collection {
        // The atm.session middleware has validated this card and session.
        $card = $authenticatedSession->card;

        return Transaction::query()
            ->whereHas('account', function (Builder $accounts) use ($card) {
                $accounts
                    ->where('accounts.customer_id', $card->customer_id)
                    ->where('accounts.status', AccountStatus::ACTIVE->value)
                    ->whereHas('cards', function (Builder $cards) use ($card) {
                        $cards->where('cards.id', $card->id);
                    });
            })
            ->with(['account', 'atm'])
            ->orderByDesc('created_at')
            ->orderByDesc('id')
            ->limit(self::MAX_TRANSACTIONS)
            ->get();
    }
}
