# TypeScript to .NET

| TypeScript | .NET |
| --- | --- |
| HttpError, HttpErrorOptions | HttpErrorException, HttpErrorOptions |
| HttpError.from(error), isHttpErrorLike | From(Exception), type pattern matching |
| HttpError.from(response), HttpError.from(problem) | FromResponseAsync, Parse on UTF-8 JSON |
| HttpError.toJSON, ProblemDetails | ToProblemDetails returning JsonObject, ToJsonBytes |
| HttpError.getResponse | ToResponse, WriteHttpErrorAsync |
| status, title, detail, expose, headers | Status, Title, Detail, Expose, Headers |
| message, cause | Message, InnerException |
| type, instance, extensions | Type, Instance, Extensions |
| StatusCode, STATUS_CODE, STATUS_TEXT | System.Net.HttpStatusCode and the exception's default Title for error statuses |
