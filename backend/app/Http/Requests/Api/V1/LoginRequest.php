<?php

namespace App\Http\Requests\Api\V1;

use Illuminate\Foundation\Http\FormRequest;

class LoginRequest extends FormRequest
{
    public function authorize(): bool
    {
        return true;
    }

    protected function prepareForValidation(): void
    {
        $cardNumber = $this->input('card_number');
        $terminalCode = $this->input('terminal_code');

        if (is_string($cardNumber)) {
            $this->merge([
                'card_number' => str_replace(
                    [' ', '-'],
                    '',
                    $cardNumber
                ),
            ]);
        }

        if (is_string($terminalCode)) {
            $this->merge([
                'terminal_code' => strtoupper(
                    trim($terminalCode)
                ),
            ]);
        }
    }

    public function rules(): array
    {
        $pinLength = (int) config(
            'smartatm.security.pin_length',
            4
        );

        return [
            'card_number' => [
                'bail',
                'required',
                'string',
                'regex:/\A[0-9]{16}\z/',
            ],

            'pin' => [
                'bail',
                'required',
                'string',
                'regex:/\A[0-9]{'.$pinLength.'}\z/',
            ],

            'terminal_code' => [
                'bail',
                'required',
                'string',
                'max:30',
                'regex:/\AATM-[0-9]{3}\z/',
            ],
        ];
    }

    public function messages(): array
    {
        return [
            'card_number.required' =>
                'The card number is required.',

            'card_number.regex' =>
                'The card number must contain exactly 16 digits.',

            'pin.required' =>
                'The PIN is required.',

            'pin.regex' =>
                'The PIN must contain the required number of digits.',

            'terminal_code.required' =>
                'The ATM terminal code is required.',

            'terminal_code.regex' =>
                'The ATM terminal code format is invalid.',
        ];
    }
}

