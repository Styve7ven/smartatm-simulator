<?php

namespace App\Console\Commands;

use App\Services\Updates\ReleasePublisher;
use Illuminate\Console\Command;
use InvalidArgumentException;
use RuntimeException;

class PublishDesktopRelease extends Command
{
    protected $signature = 'smartatm:updates:publish
        {manifest : Path to signed manifest JSON}
        {signature : Path to detached binary signature}
        {installer : Path to MSI installer}';

    protected $description = 'Verify and publish an immutable, signed SmartATM Windows desktop release';

    public function handle(ReleasePublisher $publisher): int
    {
        try {
            $release = $publisher->publish(
                (string) $this->argument('manifest'),
                (string) $this->argument('signature'),
                (string) $this->argument('installer'),
            );
        } catch (InvalidArgumentException|RuntimeException $exception) {
            // Never print SQL errors or internal filesystem paths in normal output.
            if ($exception instanceof \Illuminate\Database\QueryException) {
                $this->error('Database publication failed. Check the server log.');
                return self::FAILURE;
            }
            $this->error($exception->getMessage());
            return self::FAILURE;
        }

        $this->info('Published '.$release->filename);
        $this->line('SHA-256: '.$release->sha256);
        return self::SUCCESS;
    }
}
