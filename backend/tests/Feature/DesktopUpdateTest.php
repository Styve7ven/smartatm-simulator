<?php

namespace Tests\Feature;

use App\Models\DesktopRelease;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\File;
use OpenSSLAsymmetricKey;
use Tests\TestCase;

class DesktopUpdateTest extends TestCase
{
    use RefreshDatabase;

    private string $root;
    private OpenSSLAsymmetricKey $privateKey;
    private const LATEST = '/api/v1/updates/latest?platform=windows&arch=x64';

    protected function setUp(): void
    {
        parent::setUp();
        $this->root = sys_get_temp_dir().'/smartatm-update-test-'.bin2hex(random_bytes(12));
        mkdir($this->root, 0700);
        $key = openssl_pkey_new(['private_key_type' => OPENSSL_KEYTYPE_RSA, 'private_key_bits' => 2048]);
        $this->assertInstanceOf(OpenSSLAsymmetricKey::class, $key);
        $this->privateKey = $key;
        file_put_contents($this->root.'/public.pem', openssl_pkey_get_details($key)['key']);

        config([
            'updates.public_key_path' => $this->root.'/public.pem',
            'updates.storage_path' => $this->root.'/packages',
            'updates.max_bytes' => 1024 * 1024,
        ]);
    }

    protected function tearDown(): void
    {
        if (isset($this->root)) {
            File::deleteDirectory($this->root);
        }
        parent::tearDown();
    }

    private function prepare(string $version): array
    {
        // Signed synthetic bytes, not an executable MSI. No installation in tests.
        $installer = $this->root.'/SmartATM-'.$version.'.msi';
        file_put_contents($installer, 'synthetic release '.$version);
        $raw = json_encode([
            'schema' => 1,
            'product' => 'smartatm-desktop',
            'platform' => 'windows',
            'architecture' => 'x64',
            'version' => $version,
            'filename' => basename($installer),
            'size_bytes' => filesize($installer),
            'sha256' => hash_file('sha256', $installer),
            'notes' => ['fr' => 'Correction de test', 'en' => 'Test fix'],
        ], JSON_THROW_ON_ERROR | JSON_UNESCAPED_UNICODE)."\n";
        $manifest = $this->root.'/manifest-'.$version.'.json';
        $signature = $this->root.'/manifest-'.$version.'.sig';
        file_put_contents($manifest, $raw);
        $this->assertTrue(openssl_sign($raw, $sig, $this->privateKey, OPENSSL_ALGO_SHA256));
        file_put_contents($signature, $sig);

        return ['manifest' => $manifest, 'signature' => $signature, 'installer' => $installer];
    }

    private function publish(string $version): array
    {
        $args = $this->prepare($version);
        $this->artisan('smartatm:updates:publish', $args)->assertSuccessful();
        return $args;
    }

    public function test_empty_catalog_works_without_banking_authentication(): void
    {
        $this->getJson(self::LATEST)
            ->assertOk()
            ->assertJsonPath('success', true)
            ->assertJsonPath('data.release', null);
    }

    public function test_invalid_target_is_rejected(): void
    {
        $this->getJson('/api/v1/updates/latest?platform=linux&arch=x64')->assertUnprocessable();
        $this->getJson('/api/v1/updates/latest?platform=windows&arch=arm64')->assertUnprocessable();
        $this->getJson('/api/v1/updates/latest')->assertUnprocessable();
    }

    public function test_publish_returns_exact_signed_bytes_and_downloadable_package(): void
    {
        $args = $this->publish('1.1.0');
        $this->assertDatabaseCount('desktop_releases', 1);
        $this->getJson(self::LATEST)
            ->assertOk()
            ->assertJsonPath('data.release.manifest_base64', base64_encode(file_get_contents($args['manifest'])))
            ->assertJsonPath('data.release.signature_base64', base64_encode(file_get_contents($args['signature'])));

        $response = $this->get('/api/v1/updates/releases/1.1.0/download')
            ->assertOk()
            ->assertDownload('SmartATM-1.1.0.msi');
        $this->assertSame(
            file_get_contents($args['installer']),
            file_get_contents($response->baseResponse->getFile()->getPathname())
        );
    }

    public function test_tampered_manifest_is_rejected(): void
    {
        $args = $this->prepare('1.1.0');
        file_put_contents($args['manifest'], ' ', FILE_APPEND);
        $this->artisan('smartatm:updates:publish', $args)->assertExitCode(1);
        $this->assertDatabaseCount('desktop_releases', 0);
    }

    public function test_tampered_signature_is_rejected(): void
    {
        $args = $this->prepare('1.1.0');
        $signature = file_get_contents($args['signature']);
        $signature[0] = chr(ord($signature[0]) ^ 1);
        file_put_contents($args['signature'], $signature);
        $this->artisan('smartatm:updates:publish', $args)->assertExitCode(1);
        $this->assertDatabaseCount('desktop_releases', 0);
    }

    public function test_tampered_installer_of_equal_size_is_rejected(): void
    {
        $args = $this->prepare('1.1.0');
        $bytes = file_get_contents($args['installer']);
        $bytes[0] = 'X';
        file_put_contents($args['installer'], $bytes);
        $this->artisan('smartatm:updates:publish', $args)->assertExitCode(1);
        $this->assertDatabaseCount('desktop_releases', 0);
        $this->assertSame([], glob($this->root.'/packages/*.part'));
        $this->assertSame([], glob($this->root.'/packages/*.msi'));
    }

    public function test_truncated_installer_is_rejected(): void
    {
        $args = $this->prepare('1.1.0');
        file_put_contents($args['installer'], 'short');
        $this->artisan('smartatm:updates:publish', $args)->assertExitCode(1);
        $this->assertDatabaseCount('desktop_releases', 0);
    }

    public function test_no_public_key_means_no_publication(): void
    {
        config(['updates.public_key_path' => null]);
        $this->artisan('smartatm:updates:publish', $this->prepare('1.1.0'))->assertExitCode(1);
        $this->assertDatabaseCount('desktop_releases', 0);
    }

    public function test_version_order_is_numeric_and_published_versions_are_immutable(): void
    {
        $this->publish('1.1.9');
        $latest = $this->publish('1.1.10');
        $this->artisan('smartatm:updates:publish', $this->prepare('1.1.10'))->assertExitCode(1);
        $this->artisan('smartatm:updates:publish', $this->prepare('1.1.8'))->assertExitCode(1);
        $this->assertDatabaseCount('desktop_releases', 2);
        $this->getJson(self::LATEST)->assertJsonPath(
            'data.release.manifest_base64', base64_encode(file_get_contents($latest['manifest']))
        );
        $this->get('/api/v1/updates/releases/1.1.9/download')->assertOk();
    }

    public function test_invalid_version_or_unpublished_version_is_not_downloadable(): void
    {
        $this->getJson('/api/v1/updates/releases/1.9.0/download')->assertNotFound();
        $this->getJson('/api/v1/updates/releases/01.2.3/download')->assertNotFound();
    }

    public function test_missing_published_installer_fails_closed(): void
    {
        $this->publish('1.1.0');
        $release = DesktopRelease::query()->firstOrFail();
        unlink($this->root.'/packages/'.$release->storage_name);
        $this->getJson(self::LATEST)->assertStatus(503);
        $this->getJson('/api/v1/updates/releases/1.1.0/download')->assertStatus(503);
    }

    public function test_there_is_no_http_publication_route(): void
    {
        $this->postJson('/api/v1/updates/publish', [])->assertNotFound();
    }

    public function test_signed_invalid_version_is_rejected(): void
    {
        $this->artisan('smartatm:updates:publish', $this->prepare('256.1.0'))->assertExitCode(1);
        $this->assertDatabaseCount('desktop_releases', 0);
    }
}
