<?php

return [
    // Set an absolute path to an RSA public key PEM (never a private key).
    'public_key_path' => env('SMARTATM_UPDATE_PUBLIC_KEY_PATH'),

    // Only the application/administrator should access this directory.
    'storage_path' => storage_path('app/private/smartatm-updates'),

    // Bound publication uploads/copies without loading MSI bytes into memory.
    'max_bytes' => 536870912,
];
