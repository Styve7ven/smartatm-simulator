<?php

namespace App\Http\Resources\Api\V1;

use Illuminate\Http\Request;
use Illuminate\Http\Resources\Json\JsonResource;

class TransactionResource extends JsonResource
{
    public function toArray(Request $request): array
    {
        return [
            'reference' => $this->reference,

            'type' => $this->type->value,

            'status' => $this->status->value,

            'account_id' => $this->account_id,

            'masked_account_number' =>
                $this->account->maskedAccountNumber(),

            'currency' => $this->currency->value,

            'amount' => $this->amount,

            'fee' => $this->fee,

            'balance_before' => $this->balance_before,

            'balance_after' => $this->balance_after,

            'terminal_code' => $this->atm->terminal_code,

            'created_at' => $this->created_at->toIso8601String(),
        ];
    }
}
