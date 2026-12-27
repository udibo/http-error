# Udibo.HttpError

Return RFC 9457 Problem Details from a .NET 10 application. Install
`Udibo.HttpError` for System.Net.Http or `Udibo.HttpError.AspNetCore`
for ASP.NET Core. The adapter includes the core.

```csharp
using Udibo.HttpError;

var error = new HttpErrorException(new() { Status = 404, Message = "No such user." });
using var response = error.ToResponse();
var parsed = await HttpErrorException.FromResponseAsync(response);
if (parsed.Status != 404 || parsed.Detail != "No such user.") throw new InvalidOperationException();
```

With the ASP.NET Core adapter installed, you can also write the same error
to a response. In a handler, use the request's existing `HttpContext`.
The example creates one to run without a web server.

```csharp
var context = new Microsoft.AspNetCore.Http.DefaultHttpContext();
await Udibo.HttpError.AspNetCore.HttpResponseExtensions.WriteHttpErrorAsync(
    context.Response, error, context.RequestAborted);
```

Keep diagnostic data in the cause. A 4xx message is public by default.
A 5xx message stays private unless you explicitly enable exposure. Title,
explicit detail, instance, headers and extensions are public. Never copy
untrusted problem data directly into your own responses. Bound the response
body size and lifetime on the HTTP client before parsing it.

See [the API map](https://github.com/udibo/http-error/blob/main/csharp/EXPORTS.md) and
[design notes](https://github.com/udibo/http-error/blob/main/csharp/PORTING.md).
