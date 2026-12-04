<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('cards', function (Blueprint $table) {
            $table->id();

            $table->foreignId('customer_id')
                ->constrained('customers')
                ->restrictOnDelete();

            $table->string('card_number', 19)->unique();

            $table->string('cardholder_name', 150);

            $table->string('pin_hash');

            $table->date('expires_at');

            $table->string('status', 20)
                ->default('ACTIVE');

            $table->unsignedTinyInteger('failed_pin_attempts')
                ->default(0);

            $table->timestamp('blocked_at')->nullable();

            $table->timestamp('last_used_at')->nullable();

            $table->timestamps();
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('cards');
    }
};
