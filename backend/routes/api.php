<?php

use Illuminate\Http\Request;
use Illuminate\Support\Facades\Route;
use Illuminate\Support\Facades\DB;

Route::get('/user', function (Request $request) {
    return $request->user();
})->middleware('auth:sanctum');

/**
  * Ce premier endpoint est important, car il permet à notre interface JavaFX d'afficher l'état de la connexion au backend. 
*/

Route::prefix('v1')->group(function () {

    Route::get('/health', function () {

        try {
            DB::connection()->getPdo();

            return response()->json([
                'application' => 'SmartATM API',
                'version' => '1.0.0',
                'status' => 'online',
                'database' => 'connected',
                'timestamp' => now()->toIso8601String(),
            ]);

        } catch (\Exception $exception) {

            return response()->json([
                'application' => 'SmartATM API',
                'version' => '1.0.0',
                'status' => 'degraded',
                'database' => 'disconnected',
                'timestamp' => now()->toIso8601String(),
            ], 503);
        }
    });

});

