package httperror

import (
	"bytes"
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"unicode/utf8"
)

// Parse reads a UTF-8 problem document. Malformed bodies produce an unexposed
// problem with the response status, or 500 if that status is outside 400–599.
func Parse(status int, body []byte) *Error {
	body = bytes.TrimPrefix(body, []byte{0xef, 0xbb, 0xbf})
	if !utf8.Valid(body) {
		return unreadable(status, errors.New("invalid UTF-8 in problem details"))
	}
	var members map[string]json.RawMessage
	if err := json.Unmarshal(body, &members); err != nil {
		return unreadable(status, err)
	}
	present := func(name string) bool {
		v := members[name]
		return v != nil && !bytes.Equal(v, []byte("null"))
	}
	if !present("status") && !present("title") && !present("type") {
		return unreadable(status, errors.New("missing problem details members"))
	}
	var n float64
	if err := json.Unmarshal(members["status"], &n); err == nil && n >= 400 && n <= 599 && n == float64(int(n)) {
		status = int(n)
	}
	if !validStatus(status) {
		status = 500
	}
	member := func(name string) string {
		var s string
		_ = json.Unmarshal(members[name], &s)
		return s
	}
	e := build(Options{Status: status, Title: member("title"), Message: member("detail"), Type: member("type"), Instance: member("instance")})
	for name, value := range members {
		if !standard(name) {
			e.extensions[name] = value
		}
	}
	return e
}

func unreadable(status int, cause error) *Error {
	if !validStatus(status) {
		status = 500
	}
	expose := false
	return build(Options{Status: status, Message: "could not read problem details", Expose: &expose, Cause: cause})
}

// FromResponse consumes the body without closing it. The caller owns the body
// and controls its size and lifetime through the originating HTTP request.
func FromResponse(response *http.Response) *Error {
	if response == nil {
		return unreadable(500, errors.New("missing HTTP response"))
	}
	if response.Body == nil {
		return unreadable(response.StatusCode, io.EOF)
	}
	body, err := io.ReadAll(response.Body)
	if err != nil {
		return unreadable(response.StatusCode, err)
	}
	return Parse(response.StatusCode, body)
}
