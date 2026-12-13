---
name: udibo-http-error-php
description: Return RFC 9457 problems from a PHP application.
metadata:
  version: "0.1.0"
---

Use [the example](../../README.md) with udibo/http-error:0.1.0.
Catch HttpError at the handler. Keep public detail separate from internal
messages. Use the application's PSR-17 factories to build the response.
