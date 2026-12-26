<?php

namespace App\Services\Updates;

use App\Models\DesktopRelease;
use InvalidArgumentException;
use RuntimeException;
use Throwable;

final class ReleasePublisher
{
    public function publish(string $manifestPath, string $signaturePath, string $installerPath): DesktopRelease
    {
        $raw = $this->readBounded($manifestPath, ReleaseManifest::MAX_MANIFEST_BYTES);
        $signature = $this->readBounded($signaturePath, ReleaseManifest::MAX_SIGNATURE_BYTES);
        $publicKeyPath = config('updates.public_key_path');
        if (!is_string($publicKeyPath) || $publicKeyPath === '') {
            throw new InvalidArgumentException('Configure SMARTATM_UPDATE_PUBLIC_KEY_PATH first.');
        }
        $publicKey = $this->readBounded($publicKeyPath, 16384);
        ReleaseManifest::verify($raw, $signature, $publicKey);
        $manifest = ReleaseManifest::parse($raw, (int) config('updates.max_bytes'));
        $parts = ReleaseManifest::versionParts($manifest['version']);

        if (!is_file($installerPath) || basename($installerPath) !== $manifest['filename']) {
            throw new InvalidArgumentException('Installer is missing or its filename does not match the manifest.');
        }

        $root = (string) config('updates.storage_path');
        if ($root === '' || (!is_dir($root) && !@mkdir($root, 0700, true) && !is_dir($root))) {
            throw new RuntimeException('Unable to create private release storage.');
        }

        // A single-server MVP: serialize publication across CLI processes.
        $lock = @fopen($root.'/publication.lock', 'c');
        if ($lock === false) {
            throw new RuntimeException('Unable to open publication lock.');
        }

        $stagingPath = null;
        $finalPath = null;
        try {
            if (!flock($lock, LOCK_EX)) {
                throw new RuntimeException('Unable to acquire publication lock.');
            }
            $latest = DesktopRelease::query()->forWindowsX64()->newestFirst()->first();
            if ($latest && version_compare($manifest['version'], $latest->version, '<=')) {
                throw new InvalidArgumentException('Version must be strictly greater than the latest published release.');
            }

            $storageName = bin2hex(random_bytes(16)).'.msi';
            $stagingPath = $root.'/'.$storageName.'.part';
            $finalPath = $root.'/'.$storageName;
            $this->copyVerified($installerPath, $stagingPath, $manifest);

            if (file_exists($finalPath) || !rename($stagingPath, $finalPath)) {
                throw new RuntimeException('Unable to finalize installer storage.');
            }
            $stagingPath = null;

            // Only publish the database record after the full verified file exists.
            return DesktopRelease::query()->create([
                'platform' => 'windows',
                'architecture' => 'x64',
                'version' => $manifest['version'],
                'version_major' => $parts[0],
                'version_minor' => $parts[1],
                'version_patch' => $parts[2],
                'filename' => $manifest['filename'],
                'size_bytes' => $manifest['size_bytes'],
                'sha256' => $manifest['sha256'],
                'manifest_base64' => base64_encode($raw),
                'signature_base64' => base64_encode($signature),
                'storage_name' => $storageName,
            ]);
        } catch (Throwable $exception) {
            if ($stagingPath !== null && is_file($stagingPath)) {
                @unlink($stagingPath);
            }
            // If DB insertion failed, leave an invisible orphan rather than risk
            // deleting a committed installer's bytes after an ambiguous DB error.
            throw $exception;
        } finally {
            flock($lock, LOCK_UN);
            fclose($lock);
        }
    }

    private function readBounded(string $path, int $max): string
    {
        if (!is_file($path) || !is_readable($path)) {
            throw new InvalidArgumentException('Publication input is missing or unreadable.');
        }
        $bytes = file_get_contents($path, false, null, 0, $max + 1);
        if ($bytes === false || $bytes === '' || strlen($bytes) > $max) {
            throw new InvalidArgumentException('Publication input has an invalid size.');
        }
        return $bytes;
    }

    private function copyVerified(string $source, string $destination, array $manifest): void
    {
        $in = @fopen($source, 'rb');
        if ($in === false) {
            throw new RuntimeException('Unable to read installer.');
        }
        $out = @fopen($destination, 'xb');
        if ($out === false) {
            fclose($in);
            throw new RuntimeException('Unable to create staging installer.');
        }

        $hash = hash_init('sha256');
        $size = 0;
        try {
            if (!chmod($destination, 0600)) {
                throw new RuntimeException('Unable to restrict installer permissions.');
            }
            while (!feof($in)) {
                $chunk = fread($in, 65536);
                if ($chunk === false || ($chunk === '' && !feof($in))) {
                    throw new RuntimeException('Installer read failed.');
                }
                $size += strlen($chunk);
                if ($size > $manifest['size_bytes']) {
                    throw new InvalidArgumentException('Installer exceeds its signed size.');
                }
                hash_update($hash, $chunk);
                if ($chunk !== '' && fwrite($out, $chunk) !== strlen($chunk)) {
                    throw new RuntimeException('Installer write failed.');
                }
            }

            if ($size !== $manifest['size_bytes'] ||
                !hash_equals($manifest['sha256'], hash_final($hash))) {
                throw new InvalidArgumentException('Installer size or SHA-256 does not match the signed manifest.');
            }
            if (!fflush($out)) {
                throw new RuntimeException('Unable to flush staged installer.');
            }
        } finally {
            fclose($in);
            fclose($out);
        }
    }
}
