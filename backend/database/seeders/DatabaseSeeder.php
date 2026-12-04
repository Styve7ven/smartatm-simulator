<?php

namespace Database\Seeders;

use Illuminate\Database\Seeder;

class DatabaseSeeder extends Seeder
{
    public function run(): void
    {
        if (!app()->environment('local', 'testing')) {
            throw new \RuntimeException(
                'SmartATM demo data is restricted to local and testing environments.'
            );
        }

        $this->call([
            AtmSeeder::class,
            BankingDemoSeeder::class,
        ]);
    }
}
