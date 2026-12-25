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

        'deposit' => [

	    'USD' => [
		'minimum' => '10.00',
		'maximum' => '1000.00',
		'multiple' => '10.00',
		'fee' => '0.00',
		'presets' => [20, 50, 100, 200, 300, 500],
	    ],

	    'CDF' => [
		'minimum' => '5000.00',
		'maximum' => '1000000.00',
		'multiple' => '5000.00',
		'fee' => '0.00',
		'presets' => [
		    10000,
		    20000,
		    50000,
		    100000,
		    200000,
		    500000,
		],
	    ],

	],

        'withdrawal' => [

	    'USD' => [
		'minimum' => '10.00',
		'maximum' => '1000.00',
		'multiple' => '10.00',
		'fee' => '0.00',
		'presets' => [20, 50, 100, 200, 300, 500],
	    ],

	    'CDF' => [
		'minimum' => '5000.00',
		'maximum' => '1000000.00',
		'multiple' => '5000.00',
		'fee' => '0.00',
		'presets' => [
		    10000,
		    20000,
		    50000,
		    100000,
		    200000,
		    500000,
		],
	    ],

	],

    ],

];

