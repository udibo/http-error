# HTTP errors for Go

With Go 1.26 or later, run `go get github.com/udibo/http-error/go`.
The package uses only the standard library.

This handler returns a 404 with an `application/problem+json` body.

```go
package projects

import (
	"log"
	"net/http"

	"github.com/udibo/http-error/go"
)

func missingProject(w http.ResponseWriter, r *http.Request) {
	problem, err := httperror.New(httperror.Options{
		Status:  new(http.StatusNotFound),
		Message: "No such project.",
	})
	if err != nil {
		http.Error(w, "Internal Server Error", http.StatusInternalServerError)
		return
	}
	if err := problem.Write(w); err != nil {
		log.Printf("write problem: %v", err)
	}
}
```

The response includes `"detail":"No such project."`. A 4xx message is
public by default. Set `Expose: new(false)` for a private message. An omitted
status selects 500 and keeps the message private. Explicit `Detail`, headers
and extensions are public at every status. Use decimal strings for integer
IDs outside the range ±9007199254740991.

Use `json.Marshal(problem)` for just the body. To read a bounded response
body, pass its bytes and the HTTP status to `httperror.Parse(status, body)`.
Choose your own public response when handling a failure from another service.

See the [Go reference](https://pkg.go.dev/github.com/udibo/http-error/go)
and [porting decisions](PORTING.md).
