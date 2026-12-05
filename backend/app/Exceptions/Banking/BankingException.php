<?php

namespace App\Exceptions\Banking;

use App\Enums\ApiCode;
use RuntimeException;
use Throwable;

final class BankingException extends RuntimeException
{
    public function __construct(
        public readonly ApiCode $apiCode,
        string $message,
        public readonly int $httpStatus = 400,
        public readonly ?array $errors = null,
        ?Throwable $previous = null
    ) {
        parent::__construct(
            $message,
            0,
            $previous
        );
    }

    public static function invalidCredentials(): self
    {
        return new self(
            ApiCode::INVALID_CREDENTIALS,
            'Invalid card number or PIN.',
            401
        );
    }

    public static function cardBlocked(): self
    {
        return new self(
            ApiCode::CARD_BLOCKED,
            'This card is blocked.',
            403
        );
    }

    public static function cardExpired(): self
    {
        return new self(
            ApiCode::CARD_EXPIRED,
            'This card has expired.',
            403
        );
    }

    public static function cardInactive(): self
    {
        return new self(
            ApiCode::CARD_INACTIVE,
            'This card is inactive.',
            403
        );
    }

    public static function customerInactive(): self
    {
        return new self(
            ApiCode::CUSTOMER_INACTIVE,
            'The customer account is inactive.',
            403
        );
    }

    public static function atmNotFound(): self
    {
        return new self(
            ApiCode::ATM_NOT_FOUND,
            'ATM terminal not found.',
            404
        );
    }

    public static function atmUnavailable(): self
    {
        return new self(
            ApiCode::ATM_UNAVAILABLE,
            'This ATM terminal is unavailable.',
            503
        );
    }

    public static function sessionInvalid(): self
    {
        return new self(
            ApiCode::SESSION_INVALID,
            'Invalid ATM session.',
            403
        );
    }

    public static function sessionExpired(): self
    {
        return new self(
            ApiCode::SESSION_EXPIRED,
            'The ATM session has expired.',
            401
        );
    }

    public static function sessionTimeout(): self
    {
        return new self(
            ApiCode::SESSION_TIMEOUT,
            'The ATM session has timed out.',
            401
        );
    }

    public static function sessionAlreadyActive(): self
    {
        return new self(
            ApiCode::SESSION_ALREADY_ACTIVE,
            'An active ATM session already exists.',
            409
        );
    }

    public static function noActiveAccounts(): self
    {
        return new self(
            ApiCode::NO_ACTIVE_ACCOUNTS,
            'No active bank accounts are available.',
            403
        );
    }
}

