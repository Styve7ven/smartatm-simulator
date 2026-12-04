<?php

namespace App\Enums;

enum AtmStatus: string
{
    case ACTIVE = 'ACTIVE';
    case INACTIVE = 'INACTIVE';
    case MAINTENANCE = 'MAINTENANCE';
    case OUT_OF_SERVICE = 'OUT_OF_SERVICE';
}
