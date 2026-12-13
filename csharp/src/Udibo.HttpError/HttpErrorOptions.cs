using System.Text.Json.Nodes;

namespace Udibo.HttpError;

/// <summary>Describes one HTTP error. Only supply public text for title and detail.</summary>
public sealed class HttpErrorOptions
{
    /// <summary>HTTP error status from 400 through 599.</summary>
    public int Status { get; init; } = 500;
    /// <summary>Diagnostic message. Private unless exposed.</summary>
    public string? Message { get; init; }
    /// <summary>Short public summary, defaulting to the status title.</summary>
    public string? Title { get; init; }
    /// <summary>Explicit public detail, even when the diagnostic message stays private.</summary>
    public string? Detail { get; init; }
    /// <summary>Problem type URI reference.</summary>
    public string? Type { get; init; }
    /// <summary>URI reference for this occurrence.</summary>
    public string? Instance { get; init; }
    /// <summary>Whether to use the message as the default detail. Defaults to true for 4xx only.</summary>
    public bool? Expose { get; init; }
    /// <summary>Additional JSON members. Use decimal strings for integers outside the I-JSON safe range.</summary>
    public JsonObject? Extensions { get; init; }
    /// <summary>Response fields in order. Repeat a pair for multiple values.</summary>
    public IEnumerable<KeyValuePair<string, string>>? Headers { get; init; }
    /// <summary>Original exception for diagnostics.</summary>
    public Exception? Cause { get; init; }
}
