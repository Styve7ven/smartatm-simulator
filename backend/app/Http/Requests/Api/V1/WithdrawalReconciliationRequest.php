<?php

namespace App\Http\Requests\Api\V1;

class WithdrawalReconciliationRequest extends WithdrawalRequest
{
    public function rules(): array
    {
        return [
            ...parent::rules(),

            'original_session_uuid' => [
                'bail',
                'required',
                'string',
                'uuid',
            ],
        ];
    }
}
