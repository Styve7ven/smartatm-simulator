<?php

namespace Database\Seeders;

use App\Enums\AccountStatus;
use App\Enums\AccountType;
use App\Enums\CardStatus;
use App\Enums\Currency;
use App\Enums\CustomerStatus;
use App\Models\Account;
use App\Models\Card;
use App\Models\Customer;
use Illuminate\Database\Seeder;
use Illuminate\Support\Facades\DB;

class BankingDemoSeeder extends Seeder
{
    public function run(): void
    {
        $profiles = [
            [
                'number' => 'CUS-000001',
                'first_name' => 'Styve',
                'last_name' => 'Ndabo',
                'email' => 'styve.ndabo@example.test',
                'card_number' => '9999000000000001',
                'pin' => '1234',
                'card_status' => CardStatus::ACTIVE,
                'expired' => false,
                'usd_balance' => '2500.00',
                'cdf_balance' => '5000000.00',
            ],
            [
                'number' => 'CUS-000002',
                'first_name' => 'Shekinah',
                'last_name' => 'Soki',
                'email' => 'shekinah.soki@example.test',
                'card_number' => '9999000000000002',
                'pin' => '5678',
                'card_status' => CardStatus::ACTIVE,
                'expired' => false,
                'usd_balance' => '850.00',
                'cdf_balance' => '1500000.00',
            ],
            [
                'number' => 'CUS-000003',
                'first_name' => 'Moise',
                'last_name' => 'Kasumba',
                'email' => 'moise.kasumba@example.test',
                'card_number' => '9999000000000003',
                'pin' => '4321',
                'card_status' => CardStatus::BLOCKED,
                'expired' => false,
                'usd_balance' => '1200.00',
                'cdf_balance' => '2000000.00',
            ],
            [
                'number' => 'CUS-000004',
                'first_name' => 'Destin',
                'last_name' => 'Holusheke',
                'email' => 'destin.holusheke@example.test',
                'card_number' => '9999000000000004',
                'pin' => '2468',
                'card_status' => CardStatus::ACTIVE,
                'expired' => true,
                'usd_balance' => '750.00',
                'cdf_balance' => '950000.00',
            ],
        ];

        DB::transaction(function () use ($profiles) {
            foreach ($profiles as $index => $profile) {
                $this->createProfile(
                    $profile,
                    $index + 1
                );
            }
        });

        $this->command?->info(
            'Banking demo profiles initialized.'
        );
    }

    private function createProfile(
        array $profile,
        int $sequence
    ): void {
        $customer = Customer::firstOrCreate(
            [
                'customer_number' => $profile['number'],
            ],
            [
                'first_name' => $profile['first_name'],
                'last_name' => $profile['last_name'],
                'email' => $profile['email'],
                'status' => CustomerStatus::ACTIVE,
            ]
        );

        $usdAccount = $this->createAccount(
            $customer,
            sprintf('100000%06d', $sequence),
            Currency::USD,
            $profile['usd_balance']
        );

        $cdfAccount = $this->createAccount(
            $customer,
            sprintf('200000%06d', $sequence),
            Currency::CDF,
            $profile['cdf_balance']
        );

        $card = Card::firstOrNew([
            'card_number' => $profile['card_number'],
        ]);

        if (!$card->exists) {
            $card->fill([
                'customer_id' => $customer->id,
                'cardholder_name' => strtoupper(
                    $customer->fullName()
                ),
                'expires_at' => $profile['expired']
                    ? now()->subYear()->toDateString()
                    : now()->addYears(3)->toDateString(),
                'status' => $profile['card_status'],
            ]);

            // The model automatically hashes the PIN.
            $card->pin_hash = $profile['pin'];

            $card->failed_pin_attempts =
                $profile['card_status'] === CardStatus::BLOCKED
                    ? 3
                    : 0;

            $card->blocked_at =
                $profile['card_status'] === CardStatus::BLOCKED
                    ? now()
                    : null;

            $card->save();
        }

        if ((int) $card->customer_id !== (int) $customer->id) {
            throw new \LogicException(
                'Demo card belongs to another customer.'
            );
        }

        $card->accounts()->syncWithoutDetaching([
            $usdAccount->id => [
                'is_default' => true,
            ],
            $cdfAccount->id => [
                'is_default' => false,
            ],
        ]);
    }

    private function createAccount(
        Customer $customer,
        string $accountNumber,
        Currency $currency,
        string $initialBalance
    ): Account {
        $account = Account::firstOrNew([
            'account_number' => $accountNumber,
        ]);

        if (!$account->exists) {
            $account->fill([
                'customer_id' => $customer->id,
                'account_type' => AccountType::CURRENT,
                'currency' => $currency,
                'status' => AccountStatus::ACTIVE,
            ]);

            // Balance is intentionally not mass assignable.
            $account->balance = $initialBalance;

            $account->save();
        }

        if (
            (int) $account->customer_id !== (int) $customer->id
            || $account->currency !== $currency
        ) {
            throw new \LogicException(
                'Invalid demo account ownership or currency.'
            );
        }

        return $account;
    }
}

