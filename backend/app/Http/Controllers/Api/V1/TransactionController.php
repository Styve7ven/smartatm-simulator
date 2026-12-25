<?php

namespace App\Http\Controllers\Api\V1;

use App\Enums\ApiCode;
use App\Http\Controllers\Controller;
use App\Http\Requests\Api\V1\WithdrawalRequest;
use App\Http\Resources\Api\V1\TransactionResource;
use App\Http\Requests\Api\V1\WithdrawalReconciliationRequest;
use App\Services\Banking\TransactionHistoryService;
use App\Http\Requests\Api\V1\DepositRequest;
use App\Services\Banking\DepositService;
use App\Http\Requests\Api\V1\DepositReconciliationRequest;
use Illuminate\Http\Request;
use App\Models\AtmSession;
use App\Services\Banking\WithdrawalService;
use App\Support\ApiResponse;
use Illuminate\Http\JsonResponse;

class TransactionController extends Controller
{
	public function __construct(
	      private readonly WithdrawalService $withdrawalService,
	      private readonly TransactionHistoryService $transactionHistoryService,
	      private readonly DepositService $depositService
	  ) {
	}

	public function index(Request $request): JsonResponse
	{
	    /** @var AtmSession $session */
	    $session = $request->attributes->get('atm_session');

	    $transactions = $this->transactionHistoryService
		->recentFor($session);

	    return ApiResponse::success(
		data: TransactionResource::collection($transactions)
		    ->resolve($request),
		code: ApiCode::TRANSACTIONS_RETRIEVED,
		message: 'Transaction history retrieved successfully.'
	    )->header('Cache-Control', 'no-store, private');
	}

    public function withdrawal(
        WithdrawalRequest $request
    ): JsonResponse {
        /** @var AtmSession $session */
        $session = $request->attributes->get('atm_session');

        $validated = $request->validated();

        $transaction = $this->withdrawalService->withdraw(
            authenticatedSession: $session,
            accountId: (int) $validated['account_id'],
            amount: $validated['amount'],
            idempotencyKey: $validated['idempotency_key']
        );

        $created = $transaction->wasRecentlyCreated;

        $transaction->loadMissing([
            'account',
            'atm',
        ]);

        return ApiResponse::success(
            data: (new TransactionResource($transaction))
                ->resolve($request),
            code: ApiCode::WITHDRAWAL_SUCCESS,
            message: 'Withdrawal completed successfully.',
            status: $created ? 201 : 200
        )->header('Cache-Control', 'no-store, private');
    }

    public function reconcileWithdrawal(
	    WithdrawalReconciliationRequest $request
	): JsonResponse {
	    /** @var AtmSession $session */
	    $session = $request->attributes->get('atm_session');

	    $validated = $request->validated();

	    $result = $this->withdrawalService->reconcile(
		authenticatedSession: $session,
		originalSessionUuid: $validated['original_session_uuid'],
		accountId: (int) $validated['account_id'],
		amount: $validated['amount'],
		idempotencyKey: $validated['idempotency_key']
	    );

	    $transaction = $result['transaction'];

	    if ($transaction !== null) {
		$transaction->loadMissing([
		    'account',
		    'atm',
		]);
	    }

	    return ApiResponse::success(
		data: [
		    'status' => $result['status'],

		    'transaction' => $transaction !== null
		        ? (new TransactionResource($transaction))
		            ->resolve($request)
		        : null,
		],

		code: ApiCode::WITHDRAWAL_RECONCILED,

		message: 'Withdrawal reconciliation completed.'

	    )->header('Cache-Control', 'no-store, private');
	}

	public function deposit(
	    DepositRequest $request
	): JsonResponse {
	    /** @var AtmSession $session */
	    $session = $request->attributes->get('atm_session');

	    $validated = $request->validated();

	    $transaction = $this->depositService->deposit(
		authenticatedSession: $session,
		accountId: (int) $validated['account_id'],
		amount: $validated['amount'],
		idempotencyKey: $validated['idempotency_key']
	    );

	    $created = $transaction->wasRecentlyCreated;

	    $transaction->loadMissing([
		'account',
		'atm',
	    ]);

	    return ApiResponse::success(
		data: (new TransactionResource($transaction))
		    ->resolve($request),
		code: ApiCode::DEPOSIT_SUCCESS,
		message: 'Deposit completed successfully.',
		status: $created ? 201 : 200
	    )->header('Cache-Control', 'no-store, private');
	}

	public function reconcileDeposit(
	    DepositReconciliationRequest $request
	): JsonResponse {
	    /** @var AtmSession $session */
	    $session = $request->attributes->get('atm_session');

	    $validated = $request->validated();

	    $result = $this->depositService->reconcile(
		authenticatedSession: $session,
		originalSessionUuid: $validated['original_session_uuid'],
		accountId: (int) $validated['account_id'],
		amount: $validated['amount'],
		idempotencyKey: $validated['idempotency_key']
	    );

	    $transaction = $result['transaction'];

	    if ($transaction !== null) {
		$transaction->loadMissing([
		    'account',
		    'atm',
		]);
	    }

	    return ApiResponse::success(
		data: [
		    'status' => $result['status'],

		    'transaction' => $transaction !== null
		        ? (new TransactionResource($transaction))
		            ->resolve($request)
		        : null,
		],
		code: ApiCode::DEPOSIT_RECONCILED,
		message: 'Deposit reconciliation completed.'
	    )->header('Cache-Control', 'no-store, private');
	}
}
