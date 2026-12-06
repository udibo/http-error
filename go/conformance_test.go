package httperror_test

import (
	"bytes"
	"encoding/hex"
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"net/http/httptest"
	"os"
	"reflect"
	"strconv"
	"testing"

	httperror "github.com/udibo/http-error/go"
)

type headers http.Header

func (h *headers) UnmarshalJSON(data []byte) error {
	var fields map[string]json.RawMessage
	if err := json.Unmarshal(data, &fields); err != nil {
		return err
	}
	result := http.Header{}
	for name, value := range fields {
		var many []string
		if err := json.Unmarshal(value, &many); err != nil {
			var one string
			if err := json.Unmarshal(value, &one); err != nil {
				return err
			}
			many = []string{one}
		}
		for _, s := range many {
			result.Add(name, s)
		}
	}
	*h = headers(result)
	return nil
}

func sameJSON(t *testing.T, got, want []byte) {
	t.Helper()
	decode := func(v []byte) any {
		dec := json.NewDecoder(bytes.NewReader(v))
		dec.UseNumber()
		var result any
		if err := dec.Decode(&result); err != nil {
			t.Fatal(err)
		}
		return result
	}
	if !reflect.DeepEqual(decode(got), decode(want)) {
		t.Fatalf("got %s, want %s", got, want)
	}
}

func TestVectors(t *testing.T) {
	file, err := os.Open("../conformance/vectors/problem-details.json")
	if err != nil {
		t.Fatal(err)
	}
	defer file.Close()
	var vectors struct {
		Description string
		Serialize   []struct {
			Name, Error string
			Input       json.RawMessage
			Expected    struct {
				Status  int
				Expose  bool
				Headers headers
				Body    json.RawMessage
			}
		}
		Parse []struct {
			Name  string
			Input struct {
				Status int
				Body   string
				Hex    *string `json:"body_hex"`
			}
			Expected struct {
				Status                        int
				Expose                        bool
				Title, Detail, Type, Instance string
				Extensions                    map[string]json.RawMessage
			}
		}
		Defaults []struct {
			Status        int
			Title, Detail string
		}
	}
	dec := json.NewDecoder(file)
	dec.DisallowUnknownFields()
	if err := dec.Decode(&vectors); err != nil {
		t.Fatal(err)
	}
	if len(vectors.Serialize) == 0 || len(vectors.Parse) == 0 || len(vectors.Defaults) != 200 {
		t.Fatal("incomplete fixture")
	}
	for _, v := range vectors.Serialize {
		t.Run("serialize/"+v.Name, func(t *testing.T) {
			var in struct {
				httperror.Options
				Headers headers
			}
			dec := json.NewDecoder(bytes.NewReader(v.Input))
			dec.DisallowUnknownFields()
			err := dec.Decode(&in)
			// A fractional status cannot enter the typed constructor.
			var typeErr *json.UnmarshalTypeError
			if v.Error == "invalid status" && errors.As(err, &typeErr) && typeErr.Type == reflect.TypeFor[int]() {
				return
			}
			if err != nil {
				t.Fatal(err)
			}
			in.Options.Headers = http.Header(in.Headers)
			e, err := httperror.New(in.Options)
			if v.Error != "" {
				if err == nil || v.Error != "invalid status" {
					t.Fatalf("want %s, got %v", v.Error, err)
				}
				return
			}
			if err != nil {
				t.Fatal(err)
			}
			w := httptest.NewRecorder()
			if err := e.Write(w); err != nil {
				t.Fatal(err)
			}
			if w.Code != v.Expected.Status || e.Exposed() != v.Expected.Expose || !reflect.DeepEqual(w.Result().Header, http.Header(v.Expected.Headers)) {
				t.Fatalf("status %d, expose %v, headers %v", w.Code, e.Exposed(), w.Header())
			}
			sameJSON(t, w.Body.Bytes(), v.Expected.Body)
		})
	}
	for _, v := range vectors.Parse {
		t.Run("parse/"+v.Name, func(t *testing.T) {
			body := []byte(v.Input.Body)
			if v.Input.Hex != nil {
				var err error
				body, err = hex.DecodeString(*v.Input.Hex)
				if err != nil {
					t.Fatal(err)
				}
			}
			e := httperror.FromResponse(&http.Response{StatusCode: v.Input.Status, Body: io.NopCloser(bytes.NewReader(body))})
			want := make(map[string]any)
			for k, raw := range v.Expected.Extensions {
				want[k] = raw
			}
			want["status"], want["title"], want["detail"] = v.Expected.Status, v.Expected.Title, v.Expected.Detail
			if v.Expected.Type != "" {
				want["type"] = v.Expected.Type
			}
			if v.Expected.Instance != "" {
				want["instance"] = v.Expected.Instance
			}
			expected, err := json.Marshal(want)
			if err != nil {
				t.Fatal(err)
			}
			got, err := json.Marshal(e)
			if err != nil {
				t.Fatal(err)
			}
			sameJSON(t, got, expected)
			if e.Exposed() != v.Expected.Expose {
				t.Fatalf("expose = %v", e.Exposed())
			}
		})
	}
	for i, v := range vectors.Defaults {
		t.Run("defaults/"+strconv.Itoa(v.Status), func(t *testing.T) {
			e, err := httperror.New(httperror.Options{Status: &v.Status, Expose: new(false)})
			if err != nil {
				t.Fatal(err)
			}
			if v.Status != i+400 || e.Title() != v.Title || e.Detail() != v.Detail {
				t.Fatalf("got %d %q %q", e.StatusCode(), e.Title(), e.Detail())
			}
		})
	}
}

func TestFromAndOwnership(t *testing.T) {
	cause := errors.New("database unavailable")
	h := http.Header{"Set-Cookie": {"a=1", "b=2"}}
	value := json.RawMessage(`"secretary"`)
	e, err := httperror.New(httperror.Options{Status: new(503), Message: cause.Error(), Cause: cause, Headers: h, Extensions: map[string]json.RawMessage{"role": value}})
	if err != nil {
		t.Fatal(err)
	}
	h["Set-Cookie"][0] = "changed"
	e.Headers()["Set-Cookie"][1] = "changed"
	value[1] = 'x'
	if !reflect.DeepEqual(e.Headers().Values("Set-Cookie"), []string{"a=1", "b=2"}) {
		t.Fatal(e.Headers())
	}
	p := httperror.From(e)
	if len(p.Headers().Values("Set-Cookie")) != 0 || !errors.Is(p, cause) || p.Detail() == cause.Error() {
		t.Fatal("conversion relayed private data or lost cause")
	}
	b, err := json.Marshal(p)
	if err != nil || !bytes.Contains(b, []byte(`"role":"secretary"`)) {
		t.Fatalf("%s: %v", b, err)
	}
}

func TestExplicitZeroStatus(t *testing.T) {
	if _, err := httperror.New(httperror.Options{Status: new(0)}); err == nil {
		t.Fatal("accepted an explicit zero status")
	}
}
