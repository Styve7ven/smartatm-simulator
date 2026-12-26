<?php

use App\Http\Controllers\Api\V1\AccountController;
use App\Http\Controllers\Api\V1\AtmController;
use App\Http\Controllers\Api\V1\AuthController;
use App\Http\Controllers\Api\V1\DesktopUpdateController;
use App\Http\Controllers\Api\V1\TransactionController;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Route;

Route::prefix('v1')
    ->name('api.v1.')
    ->group(function () {

        /*
        |--------------------------------------------------------------------------
        | Public endpoints
        |--------------------------------------------------------------------------
        */

        Route::get('/health', function () {

            try {
                DB::connection()->getPdo();

                return response()->json([
                    'application' => 'SmartATM API',
                    'version' => config(
                        'smartatm.version',
                        '1.0.0'
                    ),
                    'status' => 'online',
                    'database' => 'connected',
                    'timestamp' => now()->toIso8601String(),
                ]);

            } catch (\Exception $exception) {

                return response()->json([
                    'application' => 'SmartATM API',
                    'version' => config(
                        'smartatm.version',
                        '1.0.0'
                    ),
                    'status' => 'degraded',
                    'database' => 'disconnected',
                    'timestamp' => now()->toIso8601String(),
                ], 503);
            }

        })->name('health');

        Route::get(
            '/atm/status',
            [AtmController::class, 'status']
        )->name('atm.status');

        Route::post(
            '/auth/login',
            [AuthController::class, 'login']
        )
            ->middleware('throttle:atm-login')
            ->name('auth.login');

        // Read-only release distribution before card authentication.
        Route::get('/updates/latest', [DesktopUpdateController::class, 'latest'])
            ->middleware('throttle:desktop-update-check')
            ->name('updates.latest');

        Route::get('/updates/releases/{version}/download', [DesktopUpdateController::class, 'download'])
            ->where('version', '[0-9.]+')
            ->middleware('throttle:desktop-update-download')
            ->name('updates.download');

        /*
        |--------------------------------------------------------------------------
        | Protected banking endpoints
        |--------------------------------------------------------------------------
        */

        Route::middleware([
            'auth:sanctum',
            'atm.session',
        ])->group(function () {

            Route::get(
                '/auth/me',
                [AuthController::class, 'me']
            )->name('auth.me');

            Route::post(
                '/auth/logout',
                [AuthController::class, 'logout']
            )->name('auth.logout');

            Route::get(
                '/accounts',
                [AccountController::class, 'index']
            )->name('accounts.index');

            Route::get(
	        '/transactions',
	        [TransactionController::class, 'index']
	    )->name('transactions.index');

            Route::post(
	        '/transactions/withdrawal',
	        [TransactionController::class, 'withdrawal']
	    )->name('transactions.withdrawal');

	    Route::post(
		'/transactions/withdrawal/reconcile',
		[TransactionController::class, 'reconcileWithdrawal']
	    )->name('transactions.withdrawal.reconcile');

	    Route::post(
		'/transactions/deposit',
		[TransactionController::class, 'deposit']
	    )->name('transactions.deposit');

	    Route::post(
	        '/transactions/deposit/reconcile',
	        [TransactionController::class, 'reconcileDeposit']
	    )->name('transactions.deposit.reconcile');

        });

    });
