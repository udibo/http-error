# Udibo.HttpError

Return RFC 9457 Problem Details from a .NET 10 application. Install
`Udibo.HttpError` for System.Net.Http or `Udibo.HttpError.AspNetCore`
for ASP.NET Core. The adapter includes the core.

```csharp
using Udibo.HttpError;
using Udibo.HttpError.AspNetCore;
using Microsoft.AspNetCore.Http;

var error = new HttpErrorException(new() { Status = 404, Message = "No such user." });
using var response = error.ToResponse();
var parsed = await HttpErrorException.FromResponseAsync(response);
if (parsed.Status != 404 || parsed.Detail != "No such user.") throw new InvalidOperationException();

var context = new DefaultHttpContext();
await context.Response.WriteHttpErrorAsync(error, context.RequestAborted);
```

Keep diagnostic data in the cause. A 4xx message is public by default.
A 5xx message stays private unless you explicitly enable exposure. Title,
explicit detail, instance, headers and extensions are public. Never copy
untrusted problem data directly into your own responses. Bound the response
body size and lifetime on the HTTP client before parsing it.

See [the API map](https://github.com/udibo/http-error/blob/main/csharp/EXPORTS.md) and
[design notes](https://github.com/udibo/http-error/blob/main/csharp/PORTING.md).
