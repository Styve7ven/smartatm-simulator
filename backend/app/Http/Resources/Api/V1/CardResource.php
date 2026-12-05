<?php

namespace App\Http\Resources\Api\V1;

use Illuminate\Http\Request;
use Illuminate\Http\Resources\Json\JsonResource;

class CardResource extends JsonResource
{
    public function toArray(Request $request): array
    {
        return [
            'masked_number' =>
                $this->resource->maskedCardNumber(),

            'cardholder_name' =>
                $this->cardholder_name,

            'expires_at' =>
                $this->expires_at?->format('m/y'),

            'status' =>
                $this->status->value,
        ];
    }
}

