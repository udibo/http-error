<?php

declare(strict_types=1);

use Udibo\HttpError\HttpError;

require __DIR__ . '/../vendor/autoload.php';

$map = [
    '__construct' => 'HttpError, HttpErrorOptions',
    'from' => 'HttpError.from(error)',
    'fromResponse' => 'HttpError.from(response)',
    'extensions' => 'extensions',
    'jsonSerialize' => 'toJSON, ProblemDetails',
    'toResponse' => 'getResponse',
];
$markdown = "# TypeScript to PHP export map\n\n| TypeScript | PHP |\n| --- | --- |\n";
foreach (glob(__DIR__ . '/../src/*.php') as $path) {
    $class = new ReflectionClass('Udibo\\HttpError\\' . basename($path, '.php'));
    $docs = $class->getDocComment() ?: throw new LogicException($class->name);
    if (str_contains($docs, '@internal')) {
        continue;
    }
    $members = [...$class->getProperties(ReflectionProperty::IS_PUBLIC), ...$class->getMethods(ReflectionMethod::IS_PUBLIC)];
    foreach ($members as $member) {
        if ($member->class !== $class->name) {
            continue;
        }
        if (!$member->getDocComment()) {
            throw new LogicException("Missing documentation on $member->name");
        }
        $name = $member->name;
        $target = $name;
        $source = $name;
        if ($member instanceof ReflectionMethod) {
            $source = $map[$name] ?? throw new LogicException("Unmapped method $name");
            $target .= '(' . implode(', ', array_column($member->getParameters(), 'name')) . ')';
        }
        $markdown .= "| `$source` | `{$class->getShortName()}::$target` |\n";
    }
}
$file = __DIR__ . '/../EXPORTS.md';
if (in_array('--write', $argv, true)) {
    file_put_contents($file, $markdown);
}
if ($markdown !== file_get_contents($file)) {
    throw new LogicException('Run php scripts/exports.php --write');
}
