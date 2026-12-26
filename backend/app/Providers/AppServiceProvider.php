<?php

namespace App\Providers;

use Illuminate\Cache\RateLimiting\Limit;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\RateLimiter;
use Illuminate\Support\ServiceProvider;

class AppServiceProvider extends ServiceProvider
{
    public function register(): void
    {
        //
    }

    public function boot(): void
    {
        $this->configureRateLimiting();
    }

    private function configureRateLimiting(): void
    {
        RateLimiter::for(
            'desktop-update-check',
            fn (Request $request) => Limit::perMinute(30)->by($request->ip())
        );

        RateLimiter::for(
            'desktop-update-download',
            fn (Request $request) => Limit::perMinute(6)->by($request->ip())
        );

        RateLimiter::for(
            'atm-login',
            function (Request $request) {

                $maxAttempts = max(
                    1,
                    (int) config(
                        'smartatm.security.login_rate_limit',
                        10
                    )
                );

                $decaySeconds = max(
                    1,
                    (int) config(
                        'smartatm.security.login_decay_seconds',
                        60
                    )
                );

                $cardNumber = $request->input(
                    'card_number',
                    ''
                );

                $cardNumber = is_string($cardNumber)
                    ? preg_replace('/[\s-]+/', '', $cardNumber)
                    : '';

                $limits = [
                    new Limit(
                        'atm-login:ip:' . $request->ip(),
                        $maxAttempts,
                        $decaySeconds
                    ),
                ];

                if (
                    preg_match(
                        '/\A[0-9]{16}\z/',
                        $cardNumber
                    )
                ) {
                    $cardKey = hash_hmac(
                        'sha256',
                        $cardNumber,
                        (string) config('app.key')
                    );

                    $limits[] = new Limit(
                        'atm-login:card:' . $cardKey,
                        $maxAttempts,
                        $decaySeconds
                    );
                }

                return $limits;
            }
        );
    }
}
