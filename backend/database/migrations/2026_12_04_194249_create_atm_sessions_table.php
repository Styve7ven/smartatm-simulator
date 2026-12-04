<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('atm_sessions', function (Blueprint $table) {
            $table->id();

            $table->uuid('session_uuid')->unique();

            $table->foreignId('card_id')
                ->constrained('cards')
                ->restrictOnDelete();

            $table->foreignId('atm_id')
                ->constrained('atms')
                ->restrictOnDelete();

            $table->foreignId('personal_access_token_id')
                ->nullable()
                ->unique()
                ->constrained('personal_access_tokens')
                ->nullOnDelete();

            $table->string('status', 20)
                ->default('ACTIVE');

            $table->timestamp('started_at');

            $table->timestamp('expires_at');

            $table->timestamp('last_activity_at')->nullable();

            $table->timestamp('ended_at')->nullable();

            $table->string('end_reason', 50)->nullable();

            $table->timestamps();

            $table->index(['card_id', 'status']);
            $table->index(['atm_id', 'status']);
            $table->index(['status', 'expires_at']);
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('atm_sessions');
    }
};
