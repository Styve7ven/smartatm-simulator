<?php

namespace App\Http\Controllers\Api\V1;

use App\Enums\AccountStatus;
use App\Enums\ApiCode;
use App\Http\Controllers\Controller;
use App\Http\Resources\Api\V1\AccountResource;
use App\Models\AtmSession;
use App\Support\ApiResponse;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;

class AccountController extends Controller
{
    /**
     * Retrieve the active accounts accessible
     * from the current bank card.
     */
    public function index(
        Request $request
    ): JsonResponse {
        /** @var AtmSession $session */
        $session = $request->attributes->get(
            'atm_session'
        );

        $card = $session->card;

        $accounts = $card->accounts()
            ->where(
                'accounts.customer_id',
                $card->customer_id
            )
            ->where(
                'accounts.status',
                AccountStatus::ACTIVE->value
            )
            ->orderByDesc('card_accounts.is_default')
            ->orderBy('accounts.id')
            ->get();

        return ApiResponse::success(
            data: AccountResource::collection(
                $accounts
            )->resolve($request),
            code: ApiCode::ACCOUNTS_RETRIEVED,
            message: 'Bank accounts retrieved successfully.'
        )->header('Cache-Control', 'no-store, private');
    }
}
