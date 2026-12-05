import { describe, expect, it } from "vitest";

import { HttpError, isHttpErrorLike } from "./mod.ts";

describe("HttpError", () => {
  it("is an Error named by its title, with the name not enumerable", () => {
    const error = new HttpError({ status: 404, message: "No such user." });
    expect(error).toBeInstanceOf(Error);
    expect(error.name).toBe("Not Found");
    expect(String(error)).toBe("Not Found: No such user.");
    expect(Object.keys(error)).not.toContain("name");
    expect(error.stack).toContain("No such user.");
  });

  it("renames itself when its title changes", () => {
    const error = new HttpError({ status: 400 });
    error.title = "Invalid Grant";
    expect(error.name).toBe("Invalid Grant");
  });

  it("changes its title when its name is assigned, as a subclass may do", () => {
    class NotFoundError extends HttpError {
      constructor() {
        super({ status: 404 });
        this.name = "NotFoundError";
      }
    }
    const error = new NotFoundError();
    expect([error.name, error.title]).toEqual([
      "NotFoundError",
      "NotFoundError",
    ]);
  });

  it("serializes an extension named __proto__ as a member", () => {
    const extensions = JSON.parse('{"__proto__":{"admin":true}}') as Record<
      string,
      unknown
    >;
    expect(
      JSON.parse(
        JSON.stringify(new HttpError({ status: 400, extensions }).toJSON()),
      ),
    ).toEqual(
      JSON.parse(
        '{"status":400,"title":"Bad Request","detail":"The server cannot process the request due to a client error.","__proto__":{"admin":true}}',
      ),
    );
  });

  it("keeps the internal message apart from the public detail", () => {
    const error = new HttpError({
      status: 500,
      message: "connect ECONNREFUSED 10.0.0.5:5432",
    });
    expect(error.message).toBe("connect ECONNREFUSED 10.0.0.5:5432");
    expect(error.detail).toBe(
      "The server encountered an unexpected condition.",
    );
  });

  it("uses the detail as the message when no message is given", () => {
    expect(new HttpError({ status: 400, detail: "Bad email." }).message).toBe(
      "Bad email.",
    );
  });

  it("keeps a cause, even a falsy one, and sets none when not given", () => {
    const cause = new Error("root");
    expect(new HttpError({ cause }).cause).toBe(cause);
    const falsy = new HttpError({ cause: 0 });
    expect("cause" in falsy).toBe(true);
    expect(falsy.cause).toBe(0);
    expect("cause" in new HttpError()).toBe(false);
  });

  it("accepts a Headers instance and copies it", () => {
    const headers = new Headers({ "retry-after": "30" });
    const error = new HttpError({ status: 503, headers });
    expect(error.headers.get("retry-after")).toBe("30");
    expect(headers.has("content-type")).toBe(false);
  });

  it("defaults extensions to an empty object of its own", () => {
    const first = new HttpError();
    const second = new HttpError();
    expect(first.extensions).toEqual({});
    expect(first.extensions).not.toBe(second.extensions);
  });

  it("serializes with JSON.stringify through toJSON", () => {
    expect(JSON.parse(JSON.stringify(new HttpError({ status: 409 })))).toEqual({
      status: 409,
      title: "Conflict",
      detail: "The request conflicts with the current state of the resource.",
    });
  });

  it("can be subclassed with defaults and still serialize", () => {
    class InvalidGrantError extends HttpError<{ error: string }> {
      constructor(message?: string) {
        super({
          status: 400,
          title: "Invalid Grant",
          message,
          extensions: { error: "invalid_grant" },
        });
      }
    }
    const error = new InvalidGrantError("code expired");
    expect(error).toBeInstanceOf(HttpError);
    expect(error.toJSON()).toEqual({
      status: 400,
      title: "Invalid Grant",
      detail: "code expired",
      error: "invalid_grant",
    });
  });
});

describe("HttpError.from", () => {
  it("returns an HttpError unchanged", () => {
    const error = new HttpError({ status: 418 });
    expect(HttpError.from(error)).toBe(error);
  });

  it("keeps the data of an Error with a numeric status", () => {
    const cause = new Error("root");
    const foreign = Object.assign(new Error("Slow down.", { cause }), {
      status: 429,
      title: "Rate Limited",
      type: "/errors/rate-limit",
      expose: false,
      extensions: { limit: 10 },
    });
    const error = HttpError.from(foreign);
    expect(error.toJSON()).toEqual({
      type: "/errors/rate-limit",
      status: 429,
      title: "Rate Limited",
      detail: "Too many requests have been sent in a given amount of time.",
      limit: 10,
    });
    expect(error.message).toBe("Slow down.");
    expect(error.cause).toBe(cause);
  });

  it("sends neither a foreign error's detail nor its headers", () => {
    const foreign = Object.assign(new Error("internal"), {
      status: 500,
      detail: "pg: password authentication failed for user admin",
      headers: new Headers({ "set-cookie": "a=b", "content-length": "999" }),
    });
    const error = HttpError.from(foreign);
    expect(error.detail).toBe(
      "The server encountered an unexpected condition.",
    );
    expect(Object.fromEntries(error.headers)).toEqual({
      "content-type": "application/problem+json",
    });
  });

  it("keeps a server problem's detail as its unexposed message", () => {
    const error = HttpError.from({ status: 500, detail: "secret internal" });
    expect([error.message, error.expose, error.detail]).toEqual([
      "secret internal",
      false,
      "The server encountered an unexpected condition.",
    ]);
  });

  it("does not take a foreign error's name as the title", () => {
    const foreign = Object.assign(new TypeError("bad"), { status: 400 });
    expect(HttpError.from(foreign).title).toBe("Bad Request");
  });

  it("gives a 500 for an Error with a status that is not an error status", () => {
    const foreign = Object.assign(new Error("moved"), { status: 302 });
    expect(HttpError.from(foreign).status).toBe(500);
  });

  it("wraps any other Error as an unexposed 500 caused by it", () => {
    const cause = new Error("boom");
    const error = HttpError.from(cause);
    expect([error.status, error.expose, error.message, error.cause]).toEqual([
      500,
      false,
      "boom",
      cause,
    ]);
  });

  it("reads a Problem Details object", () => {
    const error = HttpError.from({
      status: 403,
      title: "Forbidden Access",
      detail: "You do not have permission.",
      code: "E1",
    });
    expect([error.status, error.title, error.detail, error.message]).toEqual([
      403,
      "Forbidden Access",
      "You do not have permission.",
      "You do not have permission.",
    ]);
    expect(error.extensions).toEqual({ code: "E1" });
  });

  it("wraps any other value as a 500 caused by it", () => {
    const error = HttpError.from("nope");
    expect([error.status, error.message, error.cause]).toEqual([
      500,
      "unexpected error type",
      "nope",
    ]);
  });

  it("keeps the reason a response could not be parsed as the cause", async () => {
    const error = await HttpError.from(new Response("<html>", { status: 502 }));
    expect(error.message).toBe("could not parse problem details response");
    expect(error.cause).toBeInstanceOf(SyntaxError);
  });

  it("keeps the decoding failure of a body that is not UTF-8 as the cause", async () => {
    const latin1 = new Uint8Array(
      Buffer.from('{"title":"Caf\xe9","status":422}', "latin1"),
    );
    const error = await HttpError.from(new Response(latin1, { status: 409 }));
    expect([error.status, error.expose, error.title]).toEqual([
      409,
      false,
      "Conflict",
    ]);
    expect(error.message).toBe("could not parse problem details response");
    expect(error.cause).toBeInstanceOf(TypeError);
  });

  it("ignores only one leading byte-order mark", async () => {
    const error = await HttpError.from(
      new Response('\uFEFF\uFEFF{"title":"x","status":422}', {
        status: 409,
      }),
    );
    expect([error.status, error.expose]).toEqual([409, false]);
  });
});

describe("isHttpErrorLike", () => {
  it("is true for an HttpError", () => {
    expect(isHttpErrorLike(new HttpError())).toBe(true);
  });

  it("is true for an Error with a numeric status", () => {
    expect(isHttpErrorLike(Object.assign(new Error(), { status: 400 }))).toBe(
      true,
    );
  });

  it("is false for an Error without a numeric status or a plain object", () => {
    expect(isHttpErrorLike(Object.assign(new Error(), { status: "400" }))).toBe(
      false,
    );
    expect(isHttpErrorLike({ status: 400 })).toBe(false);
  });
});
