<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('accounts', function (Blueprint $table) {
            $table->id();

            $table->foreignId('customer_id')
                ->constrained('customers')
                ->restrictOnDelete();

            $table->string('account_number', 30)->unique();

            $table->string('account_type', 20)
                ->default('CURRENT');

            $table->char('currency', 3);

            $table->decimal('balance', 19, 2)
                ->default(0);

            $table->string('status', 20)
                ->default('ACTIVE');

            $table->timestamps();

            $table->index(['customer_id', 'currency']);
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('accounts');
    }
};
