// Package httperror represents HTTP failures as RFC 9457 Problem Details.
package httperror

import (
	"bytes"
	"encoding/json"
	"errors"
	"fmt"
	"maps"
	"net/http"
)

// Options describes an error. An omitted status defaults to 500. Detail, when
// supplied, is public even when the diagnostic Message is hidden.
type Options struct {
	Status                         *int
	Message, Title, Type, Instance string
	Detail                         *string
	Expose                         *bool
	Extensions                     map[string]json.RawMessage
	Headers                        http.Header
	Cause                          error
}

// Error carries diagnostic information and the corresponding public problem.
// Construct one with New.
type Error struct {
	status                                        int
	message, title, detail, problemType, instance string
	expose                                        bool
	cause                                         error
	headers                                       http.Header
	extensions                                    map[string]json.RawMessage
}

// New builds a problem with its own copies of the headers and extensions.
func New(o Options) (*Error, error) {
	status := http.StatusInternalServerError
	if o.Status != nil {
		status = *o.Status
	}
	if !validStatus(status) {
		return nil, fmt.Errorf("invalid HTTP error status %d", status)
	}
	e := build(status, o)
	e.headers = make(http.Header, len(o.Headers)+1)
	for field, values := range o.Headers {
		for _, value := range values {
			e.headers.Add(field, value)
		}
	}
	if _, set := e.headers["Content-Type"]; !set {
		e.headers.Set("Content-Type", mediaType)
	}
	for name, value := range o.Extensions {
		if standard(name) {
			continue
		}
		if value == nil {
			value = json.RawMessage("null")
		}
		if !json.Valid(value) {
			return nil, fmt.Errorf("invalid JSON in extension %q", name)
		}
		e.extensions[name] = bytes.Clone(value)
	}
	return e, nil
}

const mediaType = "application/problem+json"

func build(status int, o Options) *Error {
	title, detail := defaults(status)
	expose := status < 500
	if o.Expose != nil {
		expose = *o.Expose
	}
	if o.Title != "" {
		title = o.Title
	}
	if o.Detail != nil {
		detail = *o.Detail
	} else if expose && o.Message != "" {
		detail = o.Message
	}
	message := o.Message
	if message == "" && o.Detail != nil {
		message = *o.Detail
	}
	return &Error{status: status, title: title, detail: detail, message: message,
		expose: expose, cause: o.Cause, problemType: o.Type, instance: o.Instance,
		headers: http.Header{"Content-Type": {mediaType}}, extensions: make(map[string]json.RawMessage)}
}

func validStatus(n int) bool { return n >= 400 && n <= 599 }

func standard(name string) bool {
	switch name {
	case "type", "title", "detail", "status", "instance":
		return true
	}
	return false
}

// Error returns the diagnostic message for logs.
func (e *Error) Error() string {
	if e.message == "" {
		return e.title
	}
	return e.title + ": " + e.message
}

// Unwrap returns the original diagnostic cause.
func (e *Error) Unwrap() error { return e.cause }

// StatusCode returns the HTTP response status.
func (e *Error) StatusCode() int { return e.status }

// Title returns the short public summary.
func (e *Error) Title() string { return e.title }

// Detail returns the public explanation.
func (e *Error) Detail() string { return e.detail }

// Exposed reports whether the diagnostic message may supply the public detail.
func (e *Error) Exposed() bool { return e.expose }

// Headers returns an independent copy of the response headers.
func (e *Error) Headers() http.Header { return e.headers.Clone() }

// From converts a Go error to an HTTP error and strips source headers.
// Wrapped errors implementing StatusCode() int retain a valid HTTP error status.
func From(err error) *Error {
	var problem *Error
	if errors.As(err, &problem) && problem != nil {
		copy := *problem
		copy.headers = http.Header{"Content-Type": {mediaType}}
		return &copy
	}
	status := http.StatusInternalServerError
	o := Options{Cause: err}
	if err != nil {
		o.Message = err.Error()
	}
	var source interface {
		error
		StatusCode() int
	}
	if errors.As(err, &source) {
		if n := source.StatusCode(); validStatus(n) {
			status = n
			o.Message = source.Error()
		}
	}
	return build(status, o)
}

// MarshalJSON encodes only the public problem members and its extensions.
func (e *Error) MarshalJSON() ([]byte, error) {
	problem := make(map[string]any, len(e.extensions)+5)
	problem["status"], problem["title"], problem["detail"] = e.status, e.title, e.detail
	if e.problemType != "" {
		problem["type"] = e.problemType
	}
	if e.instance != "" {
		problem["instance"] = e.instance
	}
	for name, value := range e.extensions {
		problem[name] = value
	}
	return json.Marshal(problem)
}

// Write writes the response, preserving repeated fields in order.
func (e *Error) Write(w http.ResponseWriter) error {
	body, err := e.MarshalJSON()
	if err != nil {
		return err
	}
	maps.Copy(w.Header(), e.Headers())
	w.WriteHeader(e.status)
	_, err = w.Write(body)
	return err
}
