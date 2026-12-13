using System.Text;
using System.Text.Json.Nodes;
using Microsoft.AspNetCore.Builder;
using Microsoft.Extensions.Logging;
using Udibo.HttpError;
using Udibo.HttpError.AspNetCore;
using Xunit;

public class Vectors
{
    static IEnumerable<KeyValuePair<string, string>> Fields(JsonObject? fields)
    {
        foreach (var (name, value) in fields ?? [])
        {
            if (value is JsonArray list)
            {
                foreach (var entry in list) yield return new(name, entry!.GetValue<string>());
            }
            else yield return new(name, value!.GetValue<string>());
        }
    }

    static HttpErrorException Create(JsonNode input) => new(new()
    {
        Status = (int?)input["status"] ?? 500,
        Title = (string?)input["title"],
        Message = (string?)input["message"],
        Detail = (string?)input["detail"],
        Type = (string?)input["type"],
        Instance = (string?)input["instance"],
        Expose = (bool?)input["expose"],
        Extensions = input["extensions"]?.AsObject(),
        Headers = Fields(input["headers"]?.AsObject())
    });

    static async Task Check(HttpResponseMessage response, JsonNode expected, bool hosted, CancellationToken token)
    {
        Assert.Equal((int)expected["status"]!, (int)response.StatusCode);
        var body = await response.Content.ReadAsByteArrayAsync(token);
        Assert.Equal(body.Length, response.Content.Headers.ContentLength);
        var actual = JsonNode.Parse(body);
        Assert.True(JsonNode.DeepEquals(expected["body"], actual), $"Expected {expected}, received {actual}");
        var headers = response.Headers.NonValidated.Concat(response.Content.Headers.NonValidated)
            .Where(h => h.Key != "Content-Length" && (!hosted || h.Key is not ("Date" or "Server")))
            .SelectMany(h => h.Value.Select(v => new KeyValuePair<string, string>(h.Key.ToLowerInvariant(), v)));
        Assert.Equal(Fields(expected["headers"]!.AsObject()).OrderBy(h => h.Key), headers.OrderBy(h => h.Key));
    }

    [Fact]
    public async Task AllSharedRows()
    {
        var token = TestContext.Current.CancellationToken;
        var file = Assert.Single(Directory.GetFiles(Path.Combine(AppContext.BaseDirectory, "vectors"), "*", SearchOption.AllDirectories));
        Assert.Equal("problem-details.json", Path.GetFileName(file));
        var data = JsonNode.Parse(await File.ReadAllBytesAsync(file, token))!.AsObject();
        Assert.Equal(["defaults", "description", "parse", "serialize"], data.Select(x => x.Key).Order());
        var builder = WebApplication.CreateSlimBuilder();
        builder.Logging.ClearProviders();
        await using var app = builder.Build();
        app.Urls.Add("http://127.0.0.1:0");
        var cases = new List<HttpErrorException>();
        app.MapGet("/{index:int}", (Microsoft.AspNetCore.Http.HttpContext ctx, int index) =>
            ctx.Response.WriteHttpErrorAsync(cases[index], ctx.RequestAborted));
        await app.StartAsync(token);
        using var client = new HttpClient(new HttpClientHandler { UseCookies = false, UseProxy = false }) { BaseAddress = new Uri(app.Urls.Single()) };
        async Task Replay(HttpErrorException error, JsonNode expected)
        {
            Assert.Equal((bool)expected["expose"]!, error.Expose);
            using var core = error.ToResponse();
            await Check(core, expected, false, token);
            cases.Add(error);
            using var hosted = await client.GetAsync($"/{cases.Count - 1}", token);
            await Check(hosted, expected, true, token);
        }
        var defaults = data["defaults"]!.AsArray();
        Assert.Equal(Enumerable.Range(400, 200), defaults.Select(row => (int)row!["status"]!));
        foreach (var row in defaults)
        {
            int status = (int)row!["status"]!;
            await Replay(new(new() { Status = status }), new JsonObject
            {
                ["status"] = status,
                ["expose"] = status < 500,
                ["body"] = row.DeepClone(),
                ["headers"] = new JsonObject { ["content-type"] = "application/problem+json" }
            });
        }
        Assert.NotEmpty(data["serialize"]!.AsArray());
        foreach (var item in data["serialize"]!.AsArray())
        {
            var input = item!["input"]!;
            if (item["error"] != null)
            {
                Assert.Equal("invalid status", (string?)item["error"]);
                if (input["status"]!.AsValue().TryGetValue<int>(out _))
                    Assert.Throws<ArgumentOutOfRangeException>(() => Create(input));
                else Assert.Throws<InvalidOperationException>(() => Create(input));
            }
            else await Replay(Create(input), item["expected"]!);
        }
        Assert.NotEmpty(data["parse"]!.AsArray());
        foreach (var item in data["parse"]!.AsArray())
        {
            var input = item!["input"]!;
            var expected = item["expected"]!;
            var bytes = input["body_hex"] is { } hex ? Convert.FromHexString((string)hex!) : Encoding.UTF8.GetBytes((string)input["body"]!);
            using var source = new HttpResponseMessage((System.Net.HttpStatusCode)(int)input["status"]!) { Content = new ByteArrayContent(bytes) };
            var e = await HttpErrorException.FromResponseAsync(source, token);
            Assert.Equal((int)expected["status"]!, e.Status);
            Assert.Equal((bool)expected["expose"]!, e.Expose);
            Assert.Equal((string?)expected["title"], e.Title);
            Assert.Equal((string?)expected["detail"], e.Detail);
            Assert.Equal((string?)expected["type"], e.Type);
            Assert.Equal((string?)expected["instance"], e.Instance);
            Assert.True(JsonNode.DeepEquals(expected["extensions"], e.Extensions));
            var problem = expected["extensions"]!.DeepClone().AsObject();
            foreach (var key in new[] { "status", "title", "detail", "type", "instance" })
                if (expected[key] is { } field) problem.Add(key, field.DeepClone());
            await Replay(e, new JsonObject
            {
                ["status"] = e.Status,
                ["expose"] = e.Expose,
                ["body"] = problem,
                ["headers"] = new JsonObject { ["content-type"] = "application/problem+json" }
            });
        }
    }

    [Fact]
    public void WrappingPreservesCauseAndDropsHeaders()
    {
        var original = new HttpErrorException(new() { Headers = [new("Set-Cookie", "sid=test")] });
        var copy = HttpErrorException.From(original);
        Assert.Same(original, copy.InnerException);
        Assert.Equal("content-type", Assert.Single(copy.Headers).Key);
        var outer = new AggregateException(original);
        Assert.Same(outer, HttpErrorException.From(outer).InnerException);
    }

    [Fact]
    public async Task BodyReadFailureAndCancellation()
    {
        using var response = new HttpResponseMessage(System.Net.HttpStatusCode.BadRequest);
        using var cancelled = new CancellationTokenSource();
        cancelled.Cancel();
        await Assert.ThrowsAnyAsync<OperationCanceledException>(() => HttpErrorException.FromResponseAsync(response, cancelled.Token));
        response.Content = new ByteArrayContent([]);
        response.Content.Dispose();
        var error = await HttpErrorException.FromResponseAsync(response, TestContext.Current.CancellationToken);
        Assert.False(error.Expose);
        Assert.Equal(400, error.Status);
        Assert.IsType<ObjectDisposedException>(error.InnerException);
    }

    [Theory]
    [InlineData("Connection", "close")]
    [InlineData("bad field", "x")]
    [InlineData("X-Test", "x\r\ny")]
    public void InvalidFields(string key, string value) =>
        Assert.Throws<ArgumentException>(() => new HttpErrorException(new() { Headers = [new(key, value)] }));
}
