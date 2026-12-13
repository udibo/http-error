<?php

declare(strict_types=1);

use Nyholm\Psr7\Factory\Psr17Factory;
use PHPUnit\Framework\Attributes\DataProvider;
use PHPUnit\Framework\TestCase;
use Udibo\HttpError\HttpError;

final class ProblemDetailsTest extends TestCase
{
    public static function vectors(): iterable
    {
        $files = glob(__DIR__ . '/../../conformance/vectors/*.json');
        if (array_map('basename', $files) !== ['problem-details.json']) {
            throw new LogicException('Unmapped vector file');
        }
        $suite = json_decode(file_get_contents($files[0]), false, 512, JSON_THROW_ON_ERROR);
        unset($suite->description);
        $counts = ['serialize' => 27, 'parse' => 26, 'defaults' => 200];
        foreach ($suite as $section => $rows) {
            if (count($rows) !== ($counts[$section] ?? -1)) {
                throw new LogicException("Review changed vector inventory in $section");
            }
            unset($counts[$section]);
            foreach ($rows as $i => $row) {
                yield "$section $i " . ($row->name ?? $row->status) => [$section, $row];
            }
        }
        if ($counts !== []) {
            throw new LogicException('Missing vector section');
        }
    }

    private static function canonical(mixed $value): mixed
    {
        if (is_object($value)) {
            $fields = (array) $value;
            ksort($fields);
            return (object) array_map(self::canonical(...), $fields);
        }
        return is_array($value) ? array_map(self::canonical(...), $value) : $value;
    }

    private static function sameJson(object $expected, object $actual): void
    {
        self::assertSame(
            json_encode(self::canonical($expected), JSON_THROW_ON_ERROR),
            json_encode(self::canonical($actual), JSON_THROW_ON_ERROR),
        );
    }

    #[DataProvider('vectors')]
    public function testVector(string $section, stdClass $row): void
    {
        $factory = new Psr17Factory();
        if ($section === 'defaults') {
            $error = new HttpError(status: $row->status, expose: false);
            self::assertSame($row->title, $error->title);
            self::assertSame($row->detail, $error->detail);
            return;
        }
        $input = $row->input;
        if ($section === 'parse') {
            $body = $input->body ?? hex2bin($input->body_hex);
            $error = HttpError::fromResponse($factory->createResponse($input->status)->withBody($factory->createStream($body)));
            $actual = $error->jsonSerialize();
            $actual->expose = $error->expose;
            $expected = clone $row->expected;
            $extensions = $expected->extensions;
            unset($expected->extensions);
            self::sameJson($extensions, $error->extensions());
            self::sameJson((object) ((array) $expected + (array) $extensions), $actual);
            return;
        }
        if (isset($row->error)) {
            self::assertSame('invalid status', $row->error);
            $this->expectException(InvalidArgumentException::class);
        }
        $options = (array) $input;
        $options['headers'] = (array) ($input->headers ?? []);
        $error = new HttpError(...$options);
        $response = $error->toResponse($factory, $factory);
        self::assertSame($row->expected->status, $response->getStatusCode());
        self::assertSame($row->expected->expose, $error->expose);
        $headers = array_map(static fn($v) => (array) $v, (array) $row->expected->headers);
        self::sameJson((object) $headers, (object) $response->getHeaders());
        self::sameJson($row->expected->body, json_decode((string) $response->getBody(), false, 512, JSON_THROW_ON_ERROR));
    }

    public function testThrowableBoundary(): void
    {
        $inner = new HttpError(401, 'denied', headers: ['set-cookie' => 'private']);
        $copy = HttpError::from($inner);
        self::assertSame($inner, $copy->getPrevious());
        self::assertArrayNotHasKey('set-cookie', $copy->headers);
        self::assertSame('denied', $copy->detail);
        $outer = HttpError::from(new RuntimeException('private', 401, $inner));
        self::assertSame(500, $outer->status);
        self::assertStringNotContainsString('private', json_encode($outer, JSON_THROW_ON_ERROR));
    }

    public function testIntegerBeyondNativeRange(): void
    {
        $factory = new Psr17Factory();
        $response = $factory->createResponse(400)->withBody(
            $factory->createStream('{"status":400,"id":9223372036854775809}'),
        );
        self::assertFalse(HttpError::fromResponse($response)->expose);
    }

    public function testExplicitDetailOnCopy(): void
    {
        $error = new HttpError(400, 'diagnostic', detail: 'public');
        self::assertSame('public', HttpError::from($error)->detail);
    }

    public function testExtensionSnapshot(): void
    {
        $value = (object) ['name' => 'first'];
        $error = new HttpError(extensions: ['value' => $value]);
        $value->name = 'changed';
        $error->extensions()->value->name = 'changed';
        self::assertSame('first', $error->extensions()->value->name);
    }

    public static function invalidOptions(): iterable
    {
        yield [['extensions' => ['nested' => [9007199254740992]]]];
        yield [['headers' => ['Content-Length' => '1']]];
        yield [['headers' => ['cOnNeCtIoN' => 'close']]];
        yield [['headers' => ['TRANSFER-Encoding' => 'chunked']]];
        yield [['headers' => ['bad name' => 'x']]];
        yield [['headers' => ['x' => "y\r\nz"]]];
        yield [['status' => '404']];
    }

    #[DataProvider('invalidOptions')]
    public function testInvalidOptions(array $options): void
    {
        $this->expectException(InvalidArgumentException::class);
        new HttpError(...$options);
    }
}
