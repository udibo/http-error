# TypeScript to Go export map

| TypeScript | Go |
| --- | --- |
| HttpError, HttpErrorOptions | Error, Options, New |
| HttpError.from(error), isHttpErrorLike | From, errors.As with *Error or an error implementing StatusCode() int |
| HttpError.from(response or problem) | FromResponse, Parse |
| HttpError.toJSON, ProblemDetails | json.Marshal through Error.MarshalJSON, with json.RawMessage extension values |
| HttpError.getResponse | Error.Write(http.ResponseWriter) |
| status, title, detail, expose, headers | StatusCode(), Title(), Detail(), Exposed(), Headers() |
| message, cause | Error(), errors.Unwrap |
| type, instance, extensions | Options fields on construction and exact-name JSON members on output |
| StatusCode, STATUS_CODE, STATUS_TEXT | int and net/http status constants. The error's Title() gives the package's canonical error title. |
