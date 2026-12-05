<?php

namespace App\Http\Resources\Api\V1;

use Illuminate\Http\Request;
use Illuminate\Http\Resources\Json\JsonResource;

class AtmResource extends JsonResource
{
    /**
     * Transform the ATM terminal into an API response.
     */
    public function toArray(Request $request): array
    {
        return [
            'code' => $this->terminal_code,
            'name' => $this->name,
            'location' => $this->location,
            'status' => $this->status->value,
            'operational' => $this->resource->isOperational(),
            'supported_currencies' => config(
                'smartatm.banking.supported_currencies',
                ['USD', 'CDF']
            ),
        ];
    }
}
