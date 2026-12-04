<?php

namespace App\Enums;

enum AtmSessionStatus: string
{
    case ACTIVE = 'ACTIVE';
    case COMPLETED = 'COMPLETED';
    case EXPIRED = 'EXPIRED';
    case TERMINATED = 'TERMINATED';
}
