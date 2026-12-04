<?php

namespace App\Enums;

enum CardStatus: string
{
    case ACTIVE = 'ACTIVE';
    case INACTIVE = 'INACTIVE';
    case BLOCKED = 'BLOCKED';
    case EXPIRED = 'EXPIRED';
    case CANCELLED = 'CANCELLED';
}
