<?php

namespace App\Services\Updates;

use InvalidArgumentException;
use JsonException;

/**
 * Schema 1: RSA PKCS#1 v1.5 / SHA-256 signs the exact UTF-8 JSON bytes.
 * Signatures and manifests are transported as standard Base64.
 */
final class ReleaseManifest
{
    public const MAX_MANIFEST_BYTES = 8192;
    public const MAX_SIGNATURE_BYTES = 1024;

    public static function versionParts(string $version): array
    {
        if (!preg_match('/\A(0|[1-9][0-9]{0,2})\.(0|[1-9][0-9]{0,2})\.(0|[1-9][0-9]{0,4})\z/', $version, $matches)) {
            throw new InvalidArgumentException('Invalid numeric MSI version.');
        }

        $parts = [(int) $matches[1], (int) $matches[2], (int) $matches[3]];
        if ($parts[0] > 255 || $parts[1] > 255 || $parts[2] > 65535) {
            throw new InvalidArgumentException('MSI version is outside the supported range.');
        }
        return $parts;
    }

    public static function parse(string $raw, int $maxBytes): array
    {
        if ($raw === '' || strlen($raw) > self::MAX_MANIFEST_BYTES) {
            throw new InvalidArgumentException('Invalid manifest size.');
        }

        try {
            $manifest = json_decode($raw, true, 8, JSON_THROW_ON_ERROR);
        } catch (JsonException $exception) {
            throw new InvalidArgumentException('Invalid manifest JSON.', previous: $exception);
        }

        $keys = ['schema', 'product', 'platform', 'architecture', 'version', 'filename', 'size_bytes', 'sha256', 'notes'];
        if (!is_array($manifest) || count($manifest) !== count($keys) ||
            array_diff($keys, array_keys($manifest)) !== []) {
            throw new InvalidArgumentException('Unexpected manifest fields.');
        }

        if ($manifest['schema'] !== 1 || $manifest['product'] !== 'smartatm-desktop' ||
            $manifest['platform'] !== 'windows' || $manifest['architecture'] !== 'x64' ||
            !is_string($manifest['version'])) {
            throw new InvalidArgumentException('Unsupported release target or schema.');
        }
        self::versionParts($manifest['version']);

        if ($manifest['filename'] !== 'SmartATM-'.$manifest['version'].'.msi' ||
            !is_int($manifest['size_bytes']) || $manifest['size_bytes'] < 1 ||
            $manifest['size_bytes'] > $maxBytes ||
            !is_string($manifest['sha256']) ||
            !preg_match('/\A[a-f0-9]{64}\z/', $manifest['sha256'])) {
            throw new InvalidArgumentException('Invalid installer metadata.');
        }

        $notes = $manifest['notes'];
        if (!is_array($notes) || count($notes) !== 2 ||
            !isset($notes['fr'], $notes['en'])) {
            throw new InvalidArgumentException('Both FR and EN release notes are required.');
        }
        foreach (['fr', 'en'] as $locale) {
            if (!is_string($notes[$locale]) || trim($notes[$locale]) === '' ||
                strlen($notes[$locale]) > 2000 ||
                preg_match('/[\x00-\x08\x0b\x0c\x0e-\x1f\x7f]/', $notes[$locale])) {
                throw new InvalidArgumentException('Invalid release notes.');
            }
        }

        return $manifest;
    }

    public static function verify(string $raw, string $signature, string $publicKeyPem): void
    {
        if (strlen($signature) < 256 || strlen($signature) > self::MAX_SIGNATURE_BYTES) {
            throw new InvalidArgumentException('Invalid release signature length.');
        }

        // Avoid accidental configuration of a private signing key on the server.
        if (!str_starts_with(trim($publicKeyPem), '-----BEGIN PUBLIC KEY-----')) {
            throw new InvalidArgumentException('A public key PEM is required.');
        }
        $key = @openssl_pkey_get_public($publicKeyPem);
        $details = $key === false ? false : openssl_pkey_get_details($key);
        if ($details === false || $details['type'] !== OPENSSL_KEYTYPE_RSA ||
            $details['bits'] < 2048 || $details['bits'] > 8192) {
            throw new InvalidArgumentException('Invalid RSA public key.');
        }

        if (openssl_verify($raw, $signature, $key, OPENSSL_ALGO_SHA256) !== 1) {
            throw new InvalidArgumentException('Release signature verification failed.');
        }
    }
}
