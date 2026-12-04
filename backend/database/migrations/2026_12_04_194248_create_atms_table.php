<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('atms', function (Blueprint $table) {
            $table->id();

            $table->string('terminal_code', 30)->unique();

            $table->string('name', 100);

            $table->string('location')->nullable();

            $table->string('status', 20)
                ->default('ACTIVE');

            $table->timestamp('last_seen_at')->nullable();

            $table->timestamps();
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('atms');
    }
};
