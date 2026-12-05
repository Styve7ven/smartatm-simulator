<?php

namespace Tests;

use Illuminate\Foundation\Testing\TestCase as BaseTestCase;
use RuntimeException;

abstract class TestCase extends BaseTestCase
{
    public function createApplication()
    {
        $app = parent::createApplication();

        $connection = $app['config']->get(
            'database.default'
        );

        $database = $app['config']->get(
            "database.connections.{$connection}.database"
        );

        $username = $app['config']->get(
            "database.connections.{$connection}.username"
        );

        if (
            !$app->environment('testing')
            || $connection !== 'mysql'
            || $database !== 'smartatm_test'
            || $username !== 'smartatm_test_user'
        ) {
            throw new RuntimeException(
                'Unsafe database configuration. '
                . 'SmartATM tests must use the dedicated testing database.'
            );
        }

        $actual = $app['db']->connection()->selectOne(
            'SELECT DATABASE() AS db, CURRENT_USER() AS db_user'
        );

        if (
            $actual->db !== 'smartatm_test'
            || explode('@', $actual->db_user)[0]
                !== 'smartatm_test_user'
        ) {
            throw new RuntimeException(
                'Unsafe MySQL connection detected.'
            );
        }

        return $app;
    }
}
