<?php

namespace Database\Seeders;

use App\Enums\AtmStatus;
use App\Models\Atm;
use Illuminate\Database\Seeder;

class AtmSeeder extends Seeder
{
    public function run(): void
    {
        $terminals = [
            [
                'terminal_code' => 'ATM-001',
                'name' => 'Smart Bank Main Branch',
                'location' => 'Goma, Main Branch',
                'status' => AtmStatus::ACTIVE,
            ],
            [
                'terminal_code' => 'ATM-002',
                'name' => 'Smart Bank City Center',
                'location' => 'Goma, City Center',
                'status' => AtmStatus::ACTIVE,
            ],
            [
                'terminal_code' => 'ATM-003',
                'name' => 'Smart Bank Central Branch',
                'location' => 'Kinshasa, Central Branch',
                'status' => AtmStatus::MAINTENANCE,
            ],
            [
                'terminal_code' => 'ATM-004',
                'name' => 'Smart Bank Bukavu Branch',
                'location' => 'Bukavu, Main Branch',
                'status' => AtmStatus::OUT_OF_SERVICE,
            ],
        ];

        foreach ($terminals as $terminal) {
            Atm::firstOrCreate(
                [
                    'terminal_code' => $terminal['terminal_code'],
                ],
                $terminal
            );
        }

        $this->command?->info(
            'ATM demo terminals initialized.'
        );
    }
}

