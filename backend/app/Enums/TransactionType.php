<?php

namespace App\Enums;

enum TransactionType: string
{
    case WITHDRAWAL = 'WITHDRAWAL';

    case DEPOSIT = 'DEPOSIT';
}
