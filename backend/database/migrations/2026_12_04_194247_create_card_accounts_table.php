<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('card_accounts', function (Blueprint $table) {

            $table->foreignId('card_id')
                ->constrained('cards')
                ->cascadeOnDelete();

            $table->foreignId('account_id')
                ->constrained('accounts')
                ->cascadeOnDelete();

            $table->boolean('is_default')->default(false);

            $table->timestamps();

            $table->primary(['card_id', 'account_id']);
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('card_accounts');
    }
};
