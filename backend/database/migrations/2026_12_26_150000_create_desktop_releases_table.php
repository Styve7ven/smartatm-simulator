<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('desktop_releases', function (Blueprint $table) {
            $table->id();
            $table->string('platform', 16);
            $table->string('architecture', 16);
            $table->string('version', 16);
            $table->unsignedSmallInteger('version_major');
            $table->unsignedSmallInteger('version_minor');
            $table->unsignedInteger('version_patch');
            $table->string('filename', 80);
            $table->unsignedBigInteger('size_bytes');
            $table->char('sha256', 64);
            // Base64 preserves the signed manifest's exact bytes across databases.
            $table->text('manifest_base64');
            $table->text('signature_base64');
            $table->string('storage_name', 48)->unique();
            $table->timestamps();

            $table->unique(['platform', 'architecture', 'version'], 'desktop_releases_version_unique');
            $table->index(
                ['platform', 'architecture', 'version_major', 'version_minor', 'version_patch'],
                'desktop_releases_order_index'
            );
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('desktop_releases');
    }
};
