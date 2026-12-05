<?php

namespace App\Http\Controllers\Api\V1;

use App\Enums\ApiCode;
use App\Exceptions\Banking\BankingException;
use App\Http\Controllers\Controller;
use App\Http\Resources\Api\V1\AtmResource;
use App\Models\Atm;
use App\Support\ApiResponse;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;

class AtmController extends Controller
{
    /**
     * Retrieve the current ATM terminal status.
     */
    public function status(
        Request $request
    ): JsonResponse {
        $validated = $request->validate([
            'terminal_code' => [
                'sometimes',
                'required',
                'string',
                'max:30',
                'regex:/\AATM-[0-9]{3}\z/',
            ],
        ]);

        $terminalCode = $validated['terminal_code']
            ?? config(
                'smartatm.atm.default_terminal',
                'ATM-001'
            );

        $atm = Atm::query()
            ->where('terminal_code', $terminalCode)
            ->first();

        if (!$atm) {
            throw BankingException::atmNotFound();
        }

        return ApiResponse::success(
            data: AtmResource::make($atm)->resolve($request),
            code: ApiCode::ATM_STATUS_RETRIEVED,
            message: 'ATM terminal status retrieved successfully.'
        );
    }
}
