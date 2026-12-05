<?php

namespace App\Support;

use App\Enums\ApiCode;
use Illuminate\Http\JsonResponse;

final class ApiResponse
{
    public static function success(
        mixed $data = null,
        ApiCode $code = ApiCode::SUCCESS,
        string $message = 'Operation completed successfully.',
        int $status = 200
    ): JsonResponse {
        return response()->json([
            'success' => true,
            'code' => $code->value,
            'message' => $message,
            'data' => $data,
        ], $status);
    }

    public static function error(
        ApiCode $code,
        string $message,
        int $status = 400,
        ?array $errors = null,
        array $headers = []
    ): JsonResponse {
        return response()->json([
            'success' => false,
            'code' => $code->value,
            'message' => $message,
            'errors' => $errors,
        ], $status, $headers);
    }
}

