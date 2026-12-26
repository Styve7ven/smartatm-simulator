<?php

namespace App\Http\Controllers\Api\V1;

use App\Enums\ApiCode;
use App\Http\Controllers\Controller;
use App\Models\DesktopRelease;
use App\Services\Updates\ReleaseManifest;
use App\Support\ApiResponse;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use InvalidArgumentException;
use Symfony\Component\HttpFoundation\BinaryFileResponse;

class DesktopUpdateController extends Controller
{
    public function latest(Request $request): JsonResponse
    {
        $request->validate([
            'platform' => ['required', 'string', 'in:windows'],
            'arch' => ['required', 'string', 'in:x64'],
        ]);

        $release = DesktopRelease::query()->forWindowsX64()->newestFirst()->first();
        if ($release && $this->installerPath($release) === null) {
            return ApiResponse::error(
                code: ApiCode::INTERNAL_ERROR,
                message: 'The desktop release is temporarily unavailable.',
                status: 503
            )->header('Cache-Control', 'no-store');
        }

        return ApiResponse::success(
            data: [
                'release' => $release ? [
                    'manifest_base64' => $release->manifest_base64,
                    'signature_base64' => $release->signature_base64,
                ] : null,
            ],
            code: ApiCode::SUCCESS,
            message: 'Desktop release information retrieved successfully.'
        )->header('Cache-Control', 'no-store');
    }

    public function download(string $version): BinaryFileResponse|JsonResponse
    {
        try {
            ReleaseManifest::versionParts($version);
        } catch (InvalidArgumentException) {
            abort(404);
        }

        $release = DesktopRelease::query()->forWindowsX64()->where('version', $version)->firstOrFail();
        $path = $this->installerPath($release);
        if ($path === null) {
            return ApiResponse::error(
                code: ApiCode::INTERNAL_ERROR,
                message: 'The desktop release is temporarily unavailable.',
                status: 503
            )->header('Cache-Control', 'no-store');
        }

        $response = response()->download($path, $release->filename, [
            'Content-Type' => 'application/octet-stream',
            'Cache-Control' => 'private, no-store',
            'X-Content-Type-Options' => 'nosniff',
        ]);
        $response->setPrivate();
        return $response;
    }

    private function installerPath(DesktopRelease $release): ?string
    {
        if (!preg_match('/\A[a-f0-9]{32}\.msi\z/', $release->storage_name)) {
            return null;
        }

        $path = rtrim((string) config('updates.storage_path'), '/').'/'.$release->storage_name;
        if (!is_file($path) || is_link($path) || !is_readable($path)) {
            return null;
        }
        clearstatcache(true, $path);
        return filesize($path) === $release->size_bytes ? $path : null;
    }
}
