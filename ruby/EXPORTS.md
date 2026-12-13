# TypeScript to Ruby

All Ruby names below are relative to `Udibo::HttpError`.

| TypeScript | Ruby |
| --- | --- |
| HttpError, HttpErrorOptions | .new with keyword arguments |
| HttpError.from(error), isHttpErrorLike | .from wrapping an exception, with duck typing internal to the wrapper |
| HttpError.from(problem) | .parse with JSON bytes and status |
| HttpError.from(response) | .from_response with Net::HTTP |
| ProblemDetails, toJSON | #to_h, #to_json |
| getResponse | #to_rack and the optional ActionController module |
| status, message, title, detail, type, instance, extensions, headers, expose, cause | readers of the same name |
| StatusCode, STATUS_CODE, STATUS_TEXT | Integer status and the instance title and detail. The gem does not export a general HTTP status registry. |
