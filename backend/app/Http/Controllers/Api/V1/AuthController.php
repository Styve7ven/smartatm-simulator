<?php

namespace App\Http\Controllers\Api\V1;

use App\Enums\ApiCode;
use App\Enums\AccountStatus;
use App\Enums\SessionEndReason;
use App\Http\Controllers\Controller;
use App\Http\Requests\Api\V1\LoginRequest;
use App\Http\Resources\Api\V1\AccountResource;
use App\Http\Resources\Api\V1\AtmResource;
use App\Http\Resources\Api\V1\AtmSessionResource;
use App\Http\Resources\Api\V1\CardResource;
use App\Http\Resources\Api\V1\CustomerResource;
use App\Models\AtmSession;
use App\Services\Banking\AuthenticationService;
use App\Services\Banking\AtmSessionService;
use App\Support\ApiResponse;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;

class AuthController extends Controller
{
    public function __construct(
        private readonly AuthenticationService $authService,
        private readonly AtmSessionService $sessionService
    ) {
    }

    /**
     * Authenticate a bank card.
     */
    public function login(
        LoginRequest $request
    ): JsonResponse {
        $credentials = $request->validated();

        $result = $this->authService->login(
            $credentials['card_number'],
            $credentials['pin'],
            $credentials['terminal_code']
        );

        return ApiResponse::success(
            data: [
                'token' => $result['access_token'],
                'token_type' => $result['token_type'],

                'session' => AtmSessionResource::make(
                    $result['session']
                )->resolve($request),

                'customer' => CustomerResource::make(
                    $result['customer']
                )->resolve($request),

                'card' => CardResource::make(
                    $result['card']
                )->resolve($request),

                'terminal' => AtmResource::make(
                    $result['atm']
                )->resolve($request),

                'accounts' => AccountResource::collection(
                    $result['accounts']
                )->resolve($request),
            ],
            code: ApiCode::AUTHENTICATION_SUCCESS,
            message: 'Authentication successful.'
        )->header('Cache-Control', 'no-store, private');
    }

    /**
     * Retrieve the current banking session.
     */
    public function me(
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
            data: [
                'session' => AtmSessionResource::make(
                    $session
                )->resolve($request),

                'customer' => CustomerResource::make(
                    $card->customer
                )->resolve($request),

                'card' => CardResource::make(
                    $card
                )->resolve($request),

                'terminal' => AtmResource::make(
                    $session->atm
                )->resolve($request),

                'accounts' => AccountResource::collection(
                    $accounts
                )->resolve($request),
            ],
            code: ApiCode::SESSION_RETRIEVED,
            message: 'Banking session retrieved successfully.'
        )->header('Cache-Control', 'no-store, private');
    }

    /**
     * Close the current banking session.
     */
    public function logout(
        Request $request
    ): JsonResponse {
        /** @var AtmSession $session */
        $session = $request->attributes->get(
            'atm_session'
        );

        $this->sessionService->terminateSession(
            $session,
            SessionEndReason::USER_LOGOUT
        );

        return ApiResponse::success(
            data: [
                'session_uuid' => $session->session_uuid,
            ],
            code: ApiCode::LOGOUT_SUCCESS,
            message: 'Banking session closed successfully.'
        )->header('Cache-Control', 'no-store, private');
    }
}
