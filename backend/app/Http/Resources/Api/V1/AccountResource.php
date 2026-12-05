<?php

namespace App\Http\Resources\Api\V1;

use Illuminate\Http\Request;
use Illuminate\Http\Resources\Json\JsonResource;

class AccountResource extends JsonResource
{
    public function toArray(Request $request): array
    {
        return [
            'id' => $this->id,

            'masked_number' =>
                $this->resource->maskedAccountNumber(),

            'account_type' =>
                $this->account_type->value,

            'currency' =>
                $this->currency->value,

            'balance' =>
                (string) $this->balance,

            'formatted_balance' =>
                $this->resource->formattedBalance(),

            'status' =>
                $this->status->value,

            'is_default' => $this->whenPivotLoaded(
                'card_accounts',
                fn () => (bool) $this->pivot->is_default
            ),
        ];
    }
}
