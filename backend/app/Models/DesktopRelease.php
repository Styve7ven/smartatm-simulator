<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Builder;
use Illuminate\Database\Eloquent\Model;

class DesktopRelease extends Model
{
    protected $fillable = [
        'platform', 'architecture', 'version', 'version_major', 'version_minor',
        'version_patch', 'filename', 'size_bytes', 'sha256', 'manifest_base64',
        'signature_base64', 'storage_name',
    ];

    protected function casts(): array
    {
        return [
            'size_bytes' => 'integer',
            'version_major' => 'integer',
            'version_minor' => 'integer',
            'version_patch' => 'integer',
        ];
    }

    public function scopeForWindowsX64(Builder $query): Builder
    {
        return $query->where('platform', 'windows')->where('architecture', 'x64');
    }

    public function scopeNewestFirst(Builder $query): Builder
    {
        return $query->orderByDesc('version_major')
            ->orderByDesc('version_minor')
            ->orderByDesc('version_patch');
    }
}
