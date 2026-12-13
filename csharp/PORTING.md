# C# decisions

The [shared rules](https://github.com/udibo/oauth2/blob/main/PORTING.md)
and [Problem Details vectors](../conformance/README.md) define the contract.

| Decision | Reason |
| --- | --- |
| One options constructor and an inheritable exception | Required for derived OAuth errors and the .NET exception convention. InnerException preserves diagnostic context. |
| Integer Status with range checks | Covers unassigned error statuses. Fractional inputs fail at the type boundary. |
| Explicit From, Parse and FromResponseAsync | .NET has no single status-bearing exception interface. Only HttpErrorException retains its status. Headers belong to the original response. |
| Strict UTF-8 and case-sensitive JsonObject copies | Retains null and literal extension names including Status. Use decimal strings above 2^53 - 1 to interoperate with every reader. |
| Ordered header pairs and host-owned framing | Preserve individual Set-Cookie values and prevent response splitting. |
| Separate ASP.NET Core writer | Writing the same bytes avoids extra framework fields and keeps the core independent of ASP.NET Core. |
| Source-generated JSON metadata and XML documentation | Support native AOT callers and editor completion. |
