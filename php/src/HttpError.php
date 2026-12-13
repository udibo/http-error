<?php

declare(strict_types=1);

namespace Udibo\HttpError;

use Psr\Http\Message\ResponseFactoryInterface;
use Psr\Http\Message\ResponseInterface;
use Psr\Http\Message\StreamFactoryInterface;

/** An HTTP exception whose JSON representation contains only public Problem Details. */
class HttpError extends \RuntimeException implements \JsonSerializable
{
    /** HTTP error status from 400 to 599. */
    public readonly int $status;
    /** Human-readable problem summary. */
    public readonly string $title;
    /** Public description of this occurrence. */
    public readonly string $detail;
    /** Whether a nonempty internal message supplies a missing detail. */
    public readonly bool $expose;
    /** Optional problem type URI reference. */
    public readonly ?string $type;
    /** Optional URI reference for this occurrence. */
    public readonly ?string $instance;
    /** @var array<string, list<string>> Lowercase response fields with ordered values. */
    public readonly array $headers;
    private readonly string $extensionJson;

    /**
     * Supply public text in detail. Keep diagnostics in message and previous.
     * @param array<array-key, mixed>|\stdClass $extensions Additional JSON members.
     * @param array<string, string|list<string>> $headers Response fields.
     */
    public function __construct(
        mixed $status = 500,
        ?string $message = null,
        ?string $title = null,
        ?string $detail = null,
        ?string $type = null,
        ?string $instance = null,
        array|\stdClass $extensions = [],
        array $headers = [],
        ?bool $expose = null,
        ?\Throwable $previous = null,
    ) {
        if (!is_int($status) || $status < 400 || $status > 599) {
            throw new \InvalidArgumentException('Invalid HTTP error status');
        }
        parent::__construct($message ?? $detail ?? '', 0, $previous);
        $this->status = $status;
        [$defaultTitle, $defaultDetail] = Defaults::forStatus($status);
        $this->title = self::text($title) ?? $defaultTitle;
        $this->expose = $expose ?? $status < 500;
        $this->detail = $detail ?? ($this->expose ? self::text($message) : null) ?? $defaultDetail;
        $this->type = self::text($type);
        $this->instance = self::text($instance);
        $this->headers = self::fields($headers);
        $members = (array) $extensions;
        unset($members['status'], $members['title'], $members['detail'], $members['type'], $members['instance']);
        $this->extensionJson = json_encode((object) $members, JSON_THROW_ON_ERROR, 256);
        self::checkNumbers($this->extensions());
    }

    private static function text(mixed $value): ?string
    {
        return is_string($value) && $value !== '' ? $value : null;
    }

    private static function checkNumbers(mixed $value): void
    {
        if ((is_int($value) || is_float($value)) && abs($value) > 9007199254740991) {
            throw new \InvalidArgumentException('Supply large integers as decimal strings');
        }
        if (is_array($value) || $value instanceof \stdClass) {
            foreach ((array) $value as $item) {
                self::checkNumbers($item);
            }
        }
    }

    /**
     * @param array<string, string|list<string>> $headers
     * @return array<string, list<string>>
     */
    private static function fields(array $headers): array
    {
        $fields = [];
        foreach ($headers as $name => $values) {
            $name = strtolower($name);
            if (preg_match("/^[a-z0-9!#$%&'*+.^_\x60|~-]+$/D", $name) !== 1
                || in_array($name, ['connection', 'content-length', 'transfer-encoding'], true)) {
                throw new \InvalidArgumentException('Invalid response header name');
            }
            foreach ((array) $values as $value) {
                if (preg_match('/[\x00-\x08\x0a-\x1f\x7f]/', $value) !== 0) {
                    throw new \InvalidArgumentException('Invalid response header value');
                }
                $fields[$name][] = $value;
            }
        }
        $fields['content-type'] ??= ['application/problem+json'];
        return $fields;
    }

    /** Wrap a caught throwable without forwarding its response headers or inspecting its cause. */
    public static function from(\Throwable $error): self
    {
        if (!$error instanceof self) {
            return new self(message: $error->getMessage(), previous: $error);
        }
        return new self(
            $error->status,
            $error->getMessage(),
            $error->title,
            $error->detail,
            $error->type,
            $error->instance,
            $error->extensions(),
            expose: $error->expose,
            previous: $error,
        );
    }

    /** Read strict UTF-8 with one optional BOM. The caller must limit body size and timeout. */
    public static function fromResponse(ResponseInterface $response): self
    {
        $status = $response->getStatusCode();
        $fallback = $status >= 400 && $status <= 599 ? $status : 500;
        try {
            $body = (string) $response->getBody();
            if (str_starts_with($body, "\xef\xbb\xbf")) {
                $body = substr($body, 3);
            }
            $problem = json_decode($body, false, 256, JSON_THROW_ON_ERROR);
            if ($problem instanceof \stdClass && (isset($problem->status) || isset($problem->type) || isset($problem->title))) {
                $code = $problem->status ?? null;
                if ((is_int($code) || is_float($code)) && $code >= 400 && $code <= 599 && floor($code) === (float) $code) {
                    $fallback = (int) $code;
                }
                return new self(
                    status: $fallback,
                    message: self::text($problem->detail ?? null),
                    title: self::text($problem->title ?? null),
                    type: self::text($problem->type ?? null),
                    instance: self::text($problem->instance ?? null),
                    extensions: $problem,
                );
            }
        } catch (\JsonException|\InvalidArgumentException|\RuntimeException $cause) {
            return new self(status: $fallback, expose: false, previous: $cause);
        }
        return new self(status: $fallback, expose: false);
    }

    /** Return an independent copy of the extension object. */
    public function extensions(): \stdClass
    {
        /** @var \stdClass $object */
        $object = json_decode($this->extensionJson, false, 256, JSON_THROW_ON_ERROR);
        return $object;
    }

    /** Return the public RFC 9457 object, excluding diagnostics and headers. */
    public function jsonSerialize(): \stdClass
    {
        $problem = $this->extensions();
        $problem->status = $this->status;
        $problem->title = $this->title;
        $problem->detail = $this->detail;
        if ($this->type !== null) {
            $problem->type = $this->type;
        }
        if ($this->instance !== null) {
            $problem->instance = $this->instance;
        }
        return $problem;
    }

    /** Build a PSR-7 response with application-provided PSR-17 factories. */
    public function toResponse(ResponseFactoryInterface $responses, StreamFactoryInterface $streams): ResponseInterface
    {
        $response = $responses->createResponse($this->status);
        foreach ($this->headers as $name => $values) {
            $response = $response->withHeader($name, $values);
        }
        return $response->withBody($streams->createStream(json_encode($this, JSON_THROW_ON_ERROR)));
    }
}
