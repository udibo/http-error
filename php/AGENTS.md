# PHP checks

Read the root AGENTS.md and PORTING.md here. Run from php/ with 64-bit PHP
8.4 and Composer 2.11. The CI matrix resolves test dependencies separately on
other PHP versions. Keep behavior cases in ../conformance/vectors/.

Run composer install, composer validate --strict, composer audit,
vendor/bin/phpstan analyse, vendor/bin/php-cs-fixer fix --dry-run,
vendor/bin/composer-require-checker check, vendor/bin/composer-unused,
php scripts/exports.php and bash scripts/check-consumer.sh.
Run XDEBUG_MODE=coverage vendor/bin/phpunit --coverage-clover coverage.xml
and python3 scripts/coverage.py 100. Run python3 -m unittest discover -s scripts.
Regenerate EXPORTS.md with php scripts/exports.php --write.
