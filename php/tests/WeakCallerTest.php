<?php

// Exercise a caller that allows PHP to coerce scalar arguments.
declare(strict_types=0);

use PHPUnit\Framework\TestCase;
use Udibo\HttpError\HttpError;

final class WeakCallerTest extends TestCase
{
    public function testNumericTextIsNeverAnHttpStatus(): void
    {
        $this->expectException(InvalidArgumentException::class);
        new HttpError('404');
    }
}
