<?php

namespace App\Enums;

enum AccountStatus: string
{
    case ACTIVE = 'ACTIVE';
    case INACTIVE = 'INACTIVE';
    case FROZEN = 'FROZEN';
    case CLOSED = 'CLOSED';
}
