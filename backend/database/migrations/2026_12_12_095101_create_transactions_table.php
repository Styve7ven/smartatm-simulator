<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('transactions', function (Blueprint $table) {

            $table->id();

            $table->string('reference', 40)->unique();

            $table->uuid('idempotency_key')->unique();

            $table->foreignId('account_id')
                ->constrained('accounts')
                ->restrictOnDelete();

            $table->foreignId('card_id')
                ->constrained('cards')
                ->restrictOnDelete();

            $table->foreignId('atm_id')
                ->constrained('atms')
                ->restrictOnDelete();

            $table->foreignId('atm_session_id')
                ->constrained('atm_sessions')
                ->restrictOnDelete();

            $table->string('type', 20);

            $table->char('currency', 3);

            $table->decimal('amount', 19, 2);

            $table->decimal('fee', 19, 2)
                ->default(0);

            $table->decimal('balance_before', 19, 2);

            $table->decimal('balance_after', 19, 2);

            $table->string('status', 20);

            $table->timestamps();

            $table->index(['account_id', 'created_at']);

            $table->index(['card_id', 'created_at']);

            $table->index(['atm_id', 'created_at']);

            $table->index(['type', 'status']);
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('transactions');
    }
};
