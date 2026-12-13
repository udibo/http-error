using Microsoft.AspNetCore.Http;

namespace Udibo.HttpError.AspNetCore;

/// <summary>Writes exact Problem Details responses in ASP.NET Core.</summary>
public static class HttpResponseExtensions
{
    /// <summary>Writes the public error, replacing matching fields and preserving repeated values in order.</summary>
    public static async Task WriteHttpErrorAsync(this HttpResponse response, HttpErrorException error, CancellationToken cancellationToken = default)
    {
        cancellationToken.ThrowIfCancellationRequested();
        if (response.HasStarted) throw new InvalidOperationException("Response already started.");
        var body = error.ToJsonBytes();
        response.StatusCode = error.Status;
        foreach (var group in error.Headers.GroupBy(pair => pair.Key))
            response.Headers[group.Key] = group.Select(pair => pair.Value).ToArray();
        response.ContentLength = body.Length;
        await response.Body.WriteAsync(body, cancellationToken).ConfigureAwait(false);
    }
}
