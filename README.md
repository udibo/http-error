# Http Error

Errors that carry an HTTP status and serialize as
[RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) Problem Details, with one
package per language.

| Directory                    | Package                                                                                                   |
| ---------------------------- | --------------------------------------------------------------------------------------------------------- |
| [`typescript/`](typescript/) | [`@udibo/http-error`](typescript/README.md) on [npm](https://www.npmjs.com/package/@udibo/http-error) and [JSR](https://jsr.io/@udibo/http-error) |

Each package is versioned, tagged (`<language>-v<version>`) and released on its
own. `conformance/` will hold the test vectors every package must pass, so the
languages produce the same Problem Details for the same error.

## License

[MIT](LICENSE)
