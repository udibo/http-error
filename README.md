# Http Error

Errors that carry an HTTP status and serialize as
[RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) Problem Details, with one
package per language.

| Directory | Package |
| --- | --- |
| [`typescript/`](typescript/) | [`@udibo/http-error`](typescript/README.md) on [npm](https://www.npmjs.com/package/@udibo/http-error) and [JSR](https://jsr.io/@udibo/http-error) |
| [`rust/`](rust/) | [`udibo-http-error`](rust/crates/udibo-http-error/README.md) on [crates.io](https://crates.io/crates/udibo-http-error) |
| [`go/`](go/) | [`github.com/udibo/http-error/go`](https://pkg.go.dev/github.com/udibo/http-error/go), released as `go/vX.Y.Z` tags |
| [`python/`](python/) | [`udibo-http-error`](python/README.md) on [PyPI](https://pypi.org/project/udibo-http-error/) for Python 3.11+, import `udibo.http_error` |
| [`java/`](java/) | [`com.udibo:udibo-http-error`](java/README.md) on [Maven Central](https://central.sonatype.com/artifact/com.udibo/udibo-http-error) |
| [`csharp/`](csharp/) | [`Udibo.HttpError`](csharp/README.md) and `Udibo.HttpError.AspNetCore` on [NuGet](https://www.nuget.org/packages/Udibo.HttpError) |
| [`php/`](php/) | [`udibo/http-error`](php/README.md) on [Packagist](https://packagist.org/packages/udibo/http-error) for PHP 8.3+ |
| [`ruby/`](ruby/) | [`udibo-http_error`](ruby/README.md) on [RubyGems](https://rubygems.org/gems/udibo-http_error) for Ruby 3.4+, require `udibo/http_error` |

Each package is versioned and released on its own, and each is still 0.x: a
minor release may change the API before 1.0. [`conformance/`](conformance/)
holds the test vectors every package must pass, so the languages produce the
same Problem Details for the same error.

## License

[MIT](LICENSE)
