<?php

use App\Enums\ApiCode;
use App\Exceptions\Banking\BankingException;
use App\Support\ApiResponse;
use Illuminate\Auth\AuthenticationException;
use Illuminate\Foundation\Application;
use Illuminate\Foundation\Configuration\Exceptions;
use Illuminate\Foundation\Configuration\Middleware;
use Illuminate\Http\Request;
use Illuminate\Validation\ValidationException;
use Symfony\Component\HttpKernel\Exception\HttpExceptionInterface;
use App\Http\Middleware\EnsureAtmSessionIsValid;

return Application::configure(
    basePath: dirname(__DIR__)
)
    ->withRouting(
        web: __DIR__.'/../routes/web.php',
        api: __DIR__.'/../routes/api.php',
        commands: __DIR__.'/../routes/console.php',
        health: '/up',
    )
    ->withMiddleware(function (Middleware $middleware): void {

       $middleware->alias([
           'atm.session' => EnsureAtmSessionIsValid::class,
       ]);

        $middleware->trimStrings(except: [
           'pin',
       ]);

    })
    ->withExceptions(function (Exceptions $exceptions): void {

        $exceptions->shouldRenderJsonWhen(
            fn (Request $request) =>
                $request->is('api/*')
                || $request->expectsJson(),
        );

        // Expected banking exceptions.
        $exceptions->dontReport([
            BankingException::class,
        ]);

        // Banking business errors.
        $exceptions->render(
            function (
                BankingException $exception,
                Request $request
            ) {
                if (!$request->is('api/v1/*')) {
                    return null;
                }

                return ApiResponse::error(
                    code: $exception->apiCode,
                    message: $exception->getMessage(),
                    status: $exception->httpStatus,
                    errors: $exception->errors
                );
            }
        );

        // Request validation errors.
        $exceptions->render(
            function (
                ValidationException $exception,
                Request $request
            ) {
                if (!$request->is('api/v1/*')) {
                    return null;
                }

                return ApiResponse::error(
                    code: ApiCode::VALIDATION_ERROR,
                    message: 'The provided data is invalid.',
                    status: 422,
                    errors: $exception->errors()
                );
            }
        );

        // Missing or invalid authentication token.
        $exceptions->render(
            function (
                AuthenticationException $exception,
                Request $request
            ) {
                if (!$request->is('api/v1/*')) {
                    return null;
                }

                return ApiResponse::error(
                    code: ApiCode::UNAUTHENTICATED,
                    message: 'Authentication is required.',
                    status: 401,
                    headers: [
                        'WWW-Authenticate' => 'Bearer',
                    ]
                );
            }
        );

        // Standard HTTP exceptions.
        $exceptions->render(
            function (
                HttpExceptionInterface $exception,
                Request $request
            ) {
                if (!$request->is('api/v1/*')) {
                    return null;
                }

                $status = $exception->getStatusCode();

                $response = match ($status) {
                    403 => [
                        ApiCode::FORBIDDEN,
                        'Access denied.',
                    ],
                    404 => [
                        ApiCode::NOT_FOUND,
                        'The requested resource was not found.',
                    ],
                    405 => [
                        ApiCode::METHOD_NOT_ALLOWED,
                        'The HTTP method is not allowed.',
                    ],
                    429 => [
                        ApiCode::TOO_MANY_REQUESTS,
                        'Too many requests. Please try again later.',
                    ],
                    500 => [
                        ApiCode::INTERNAL_ERROR,
                        'An unexpected server error occurred.',
                    ],
                    default => null,
                };

                if ($response === null) {
                    return null;
                }

                return ApiResponse::error(
                    code: $response[0],
                    message: $response[1],
                    status: $status,
                    headers: $exception->getHeaders()
                );
            }
        );

        $exceptions->dontFlash([
            'current_password',
            'password',
            'password_confirmation',
            'pin',
            'card_number',
        ]);

    })->create();
