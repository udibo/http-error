using System.Net;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;
using System.Text.Json.Serialization;

namespace Udibo.HttpError;

/// <summary>An HTTP error with a public RFC 9457 representation and a separate diagnostic message.</summary>
/// <example><code>throw new HttpErrorException(new() { Status = 404, Message = "No such user." });</code></example>
public class HttpErrorException : Exception
{
    private readonly JsonObject extensions = new();
    private static readonly UTF8Encoding StrictUtf8 = new(false, true);

    /// <summary>Copies the supplied options. With no options, creates a private 500 error.</summary>
    public HttpErrorException(HttpErrorOptions? options = null)
        : base(options?.Message ?? "", options?.Cause)
    {
        options ??= new();
        Status = options.Status;
        var defaults = Defaults.For(Status);
        Expose = options.Expose ?? Status < 500;
        Title = Nonempty(options.Title) ?? defaults.Title;
        Detail = options.Detail ?? (Expose ? Nonempty(Message) : null) ?? defaults.Detail;
        Type = Nonempty(options.Type);
        Instance = Nonempty(options.Instance);
        if (options.Extensions is { } members)
        {
            foreach (var (key, value) in members)
            {
                if (key is "type" or "status" or "title" or "detail" or "instance") continue;
                extensions.Add(key, value?.DeepClone());
            }
        }
        var headers = new List<KeyValuePair<string, string>>();
        bool hasType = false;
        foreach (var (name, value) in options.Headers ?? [])
        {
            if (string.IsNullOrEmpty(name) || name.Any(c => !char.IsAsciiLetterOrDigit(c) && !"!#$%&'*+-.^_`|~".Contains(c))
                || value is null || value.Any(c => c != '\t' && char.IsControl(c)))
                throw new ArgumentException("Invalid HTTP field.", nameof(options));
            var field = name.ToLowerInvariant();
            if (field is "content-length" or "transfer-encoding" or "connection")
                throw new ArgumentException("The host controls response framing.", nameof(options));
            hasType |= field == "content-type";
            headers.Add(new(field, value));
        }
        if (!hasType) headers.Add(new("content-type", "application/problem+json"));
        Headers = headers.AsReadOnly();
    }

    /// <summary>HTTP response status.</summary>
    public int Status { get; }
    /// <summary>Public summary.</summary>
    public string Title { get; }
    /// <summary>Public explanation of this occurrence.</summary>
    public string Detail { get; }
    /// <summary>Whether the diagnostic message may supply the detail.</summary>
    public bool Expose { get; }
    /// <summary>Problem type URI reference, if supplied.</summary>
    public string? Type { get; }
    /// <summary>Occurrence URI reference, if supplied.</summary>
    public string? Instance { get; }
    /// <summary>Independent copy of additional problem members.</summary>
    public JsonObject Extensions => (JsonObject)extensions.DeepClone();
    /// <summary>Response fields with lower-case names and repeated values in order.</summary>
    public IReadOnlyList<KeyValuePair<string, string>> Headers { get; }

    private static string? Nonempty(string? text) => string.IsNullOrEmpty(text) ? null : text;

    /// <summary>Wraps an exception without forwarding its headers. Unrecognized exceptions become private 500 errors.</summary>
    public static HttpErrorException From(Exception error) =>
        error is HttpErrorException e ? new(new()
        {
            Cause = e,
            Status = e.Status,
            Title = e.Title,
            Detail = e.Detail,
            Message = e.Message,
            Type = e.Type,
            Instance = e.Instance,
            Extensions = e.extensions,
            Expose = e.Expose
        }) : new(new() { Cause = error, Message = error.Message });

    /// <summary>Reads a caller-owned response. Limit the response size on the HTTP client.</summary>
    public static async Task<HttpErrorException> FromResponseAsync(HttpResponseMessage response, CancellationToken cancellationToken = default)
    {
        cancellationToken.ThrowIfCancellationRequested();
        int status = (int)response.StatusCode;
        byte[] bytes;
        try
        {
            bytes = await response.Content.ReadAsByteArrayAsync(cancellationToken).ConfigureAwait(false);
        }
        catch (Exception e) when (e is not OperationCanceledException || !cancellationToken.IsCancellationRequested)
        {
            return new(new() { Status = status is >= 400 and <= 599 ? status : 500, Cause = e, Expose = false });
        }
        return Parse(status, bytes);
    }

    /// <summary>Parses strict UTF-8 Problem Details. Unreadable bodies yield an unexposed error.</summary>
    public static HttpErrorException Parse(int status, ReadOnlySpan<byte> body)
    {
        int fallback = status is >= 400 and <= 599 ? status : 500;
        try
        {
            if (body.StartsWith(Encoding.UTF8.Preamble)) body = body[3..];
            using var document = JsonDocument.Parse(StrictUtf8.GetString(body));
            var root = document.RootElement;
            if (root.ValueKind == JsonValueKind.Object)
            {
                var members = new JsonObject();
                foreach (var field in root.EnumerateObject())
                    members[field.Name] = JsonNode.Parse(field.Value.GetRawText());
                if (members["status"] != null || members["title"] != null || members["type"] != null)
                {
                    string? Text(string key) => members[key] is JsonValue v && v.TryGetValue<string>(out var s) ? Nonempty(s) : null;
                    // Decimal conversion can round a fraction to an integer. Compare exact JSON values too.
                    int problemStatus = fallback;
                    if (root.TryGetProperty("status", out var number) && number.ValueKind == JsonValueKind.Number
                        && number.TryGetDecimal(out var n) && n is >= 400 and <= 599
                        && JsonElement.DeepEquals(number, JsonElement.Parse(((int)n).ToString(System.Globalization.CultureInfo.InvariantCulture))))
                        problemStatus = (int)n;
                    return new(new()
                    {
                        Status = problemStatus,
                        Message = Text("detail"),
                        Title = Text("title"),
                        Type = Text("type"),
                        Instance = Text("instance"),
                        Extensions = members
                    });
                }
            }
        }
        catch (Exception e) when (e is JsonException or DecoderFallbackException or InvalidOperationException)
        {
            return new(new() { Status = fallback, Expose = false, Cause = e });
        }
        return new(new() { Status = fallback, Expose = false });
    }

    /// <summary>Builds the public problem without diagnostic metadata.</summary>
    public JsonObject ToProblemDetails()
    {
        var result = Extensions;
        if (Type != null) result.Add("type", Type);
        result.Add("status", Status);
        result.Add("title", Title);
        result.Add("detail", Detail);
        if (Instance != null) result.Add("instance", Instance);
        return result;
    }

    /// <summary>Serializes only public members as UTF-8 JSON.</summary>
    public byte[] ToJsonBytes() => JsonSerializer.SerializeToUtf8Bytes(ToProblemDetails(), ProblemJson.Default.JsonObject);

    /// <summary>Creates a response for the caller to dispose.</summary>
    public HttpResponseMessage ToResponse()
    {
        var response = new HttpResponseMessage((HttpStatusCode)Status) { Content = new ByteArrayContent(ToJsonBytes()) };
        foreach (var (name, value) in Headers)
        {
            if (!response.Headers.TryAddWithoutValidation(name, value) && !response.Content.Headers.TryAddWithoutValidation(name, value))
                throw new InvalidOperationException($"Unsupported response header {name}.");
        }
        return response;
    }
}

[JsonSerializable(typeof(JsonObject))]
internal partial class ProblemJson : JsonSerializerContext;
