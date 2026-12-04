# Http Error

Errors that carry an HTTP status and serialize as
[RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) Problem Details, with one
package per language.

| Directory                    | Package                                                                                                   |
| ---------------------------- | --------------------------------------------------------------------------------------------------------- |
| [`typescript/`](typescript/) | [`@udibo/http-error`](typescript/README.md) on [npm](https://www.npmjs.com/package/@udibo/http-error) and [JSR](https://jsr.io/@udibo/http-error) |
| [`rust/`](rust/)             | [`udibo-http-error`](rust/crates/udibo-http-error/README.md), not yet published to crates.io              |

Each package is versioned and released on its own. [`conformance/`](conformance/)
holds the test vectors every package must pass, so the languages produce the
same Problem Details for the same error.

## License

[MIT](LICENSE)
