<?php

return [

    'name' => 'SmartATM',

    'version' => '1.0.0',

    'security' => [

        'pin_length' => 4,

        'max_pin_attempts' => 3,

        'session_lifetime_minutes' => 10,

        'idle_timeout_seconds' => 120,

        'login_rate_limit' => 10,

        'login_decay_seconds' => 60,

    ],

    'atm' => [

        'default_terminal' => env(
            'SMARTATM_TERMINAL_CODE',
            'ATM-001'
        ),

    ],

    'banking' => [

        'supported_currencies' => [
            'USD',
            'CDF',
        ],

        'default_currency' => 'USD',

    ],

];

