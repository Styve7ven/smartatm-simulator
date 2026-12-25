<?php

namespace App\Http\Requests\Api\V1;

use Illuminate\Foundation\Http\FormRequest;

class WithdrawalRequest extends FormRequest
{
    public function authorize(): bool
    {
        return true;
    }

    protected function prepareForValidation(): void
    {
        $key = $this->input('idempotency_key');

        if (is_string($key)) {
            $this->merge([
                'idempotency_key' => strtolower($key),
            ]);
        }
    }

    public function rules(): array
    {
        return [
            'account_id' => [
                'bail',
                'required',
                'integer',
                'min:1',
            ],

            'amount' => [
                'bail',
                'required',
                'string',
                'regex:/\A[0-9]{1,17}(\.[0-9]{1,2})?\z/',
            ],

            'idempotency_key' => [
                'bail',
                'required',
                'string',
                'uuid',
            ],
        ];
    }

    public function messages(): array
    {
        return [
            'account_id.required' =>
                'A bank account is required.',

            'amount.required' =>
                'The withdrawal amount is required.',

            'amount.regex' =>
                'The amount must be a valid decimal value.',

            'idempotency_key.required' =>
                'An idempotency key is required.',

            'idempotency_key.uuid' =>
                'The idempotency key must be a valid UUID.',
        ];
    }
}
