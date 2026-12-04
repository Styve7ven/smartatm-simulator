<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('customers', function (Blueprint $table) {
            $table->id();

            $table->string('customer_number', 30)->unique();
            $table->string('first_name', 100);
            $table->string('last_name', 100);

            $table->string('email')->nullable()->unique();
            $table->string('phone', 30)->nullable();

            $table->string('status', 20)->default('ACTIVE');

            $table->timestamps();
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('customers');
    }
};
