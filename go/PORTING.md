# Porting HTTP errors to Go

The module is `github.com/udibo/http-error/go`, with package name `httperror`.
It uses the standard library and supports Go 1.26 and later.

| Decision | Reason |
| --- | --- |
| `New(Options) (*Error, error)` | A zero-value options struct describes a 500. The integer status rejects fractions at the type boundary. Pointers distinguish an omitted status, detail or expose option from an explicit zero, empty string or false. For example, use `Status: new(404)`. |
| `Error()` for diagnostics, `Detail()` for clients | A parsed detail is a diagnostic message subject to the status exposure rule. A caller may supply an explicitly public detail in the constructor. |
| `errors.As` and `Unwrap` | Wrapped HTTP errors retain their status. Converting an error with `From` or parsing an HTTP response starts a fresh set of headers. Writing an error directly preserves its own headers, including repeated fields. |
| `map[string]json.RawMessage` for extensions | Every key and JSON type survives unmarshaling, including null and case variants of standard names. Numbers retain their JSON precision. Carry large identifiers as decimal strings for I-JSON interoperability. |
| `FromResponse` and `Write` | The HTTP client owns the response body and request context. The server writes to its ordinary response writer. Applications can inspect the JSON alone with `json.Marshal`. |

Run `go test -race ./...` and `go vet ./...` from this directory. The vector tests read the repository's shared fixtures directly.

A release is a `go/vX.Y.Z` tag, which the Go module proxy serves as it is. Tag one only when the owner asks, with `gh workflow run tag-release.yml --ref main -f tag=go/vX.Y.Z`. It tags the newest commit on `main` with the deploy key, once Go CI has passed on it.
