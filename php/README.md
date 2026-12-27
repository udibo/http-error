# HTTP errors for PHP

Build RFC 9457 Problem Details with PHP 8.3 or later on a 64-bit platform.
The package uses PSR-7 messages and PSR-17 factories. Bring the implementation
your application already uses. The example uses Nyholm PSR-7.

Run `composer require udibo/http-error nyholm/psr7` for this example.
Save the file beside `composer.json` and run it with PHP.

```php
<?php
require __DIR__ . '/vendor/autoload.php';

use Nyholm\Psr7\Factory\Psr17Factory;
use Udibo\HttpError\HttpError;

$factory = new Psr17Factory();
$error = new HttpError(
    status: 422,
    detail: 'Enter a valid email address.',
    extensions: ['field' => 'email'],
);
$response = $error->toResponse($factory, $factory);
assert($response->getStatusCode() === 422);
assert(HttpError::fromResponse($response)->detail === $error->detail);
```

Throw an error and catch it at your HTTP boundary. Explicit detail, title,
extensions and headers are public. Messages default to public for 4xx and
private for 5xx. Use `expose: false` for private diagnostics on a client error.
Keep sensitive data out of exception messages and logs.

Use `HttpError::from($throwable)` to wrap a failure without forwarding headers.
For upstream responses, limit the response size and timeout in the transport
before calling `fromResponse()`. It reads the entire stream. Treat parsed
fields as untrusted data. Supply IDs outside the safe integer range as strings.
