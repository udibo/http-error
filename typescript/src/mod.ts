/**
 * Errors that carry an HTTP status and serialize as
 * [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) Problem Details.
 *
 * An {@link HttpError} is data: a status, the Problem Details members (`type`,
 * `title`, `detail`, `instance` and extensions), response headers, and
 * whether its message is safe to show. The vectors in the repository's
 * `conformance/` directory pin how that data serializes, so every language's
 * package produces the same response.
 *
 * @example
 * ```ts
 * import { HttpError } from "@udibo/http-error";
 *
 * const error = new HttpError({ status: 404, message: "No such user." });
 * error.toJSON(); // { status: 404, title: "Not Found", detail: "No such user." }
 * ```
 *
 * @module
 */
import { STATUS_TEXT, type StatusCode } from "./status.ts";

const DEFAULT_DETAILS: Partial<Record<number, string>> = {
  400: "The server cannot process the request due to a client error.",
  401: "Authentication is required to access this resource.",
  402: "Payment is required to access this resource.",
  403: "You do not have permission to access this resource.",
  404: "The requested resource could not be found.",
  405: "The request method is not supported for this resource.",
  406: "The server cannot produce a response matching the acceptable values.",
  407: "Proxy authentication is required.",
  408: "The server timed out waiting for the request.",
  409: "The request conflicts with the current state of the resource.",
  410: "The requested resource is no longer available.",
  411: "The request requires a Content-Length header.",
  412: "A precondition in the request headers was not met.",
  413: "The request body is larger than the server is willing to process.",
  414: "The request URI is longer than the server is willing to process.",
  415: "The request uses a media type that is not supported.",
  416: "The requested range cannot be satisfied.",
  417: "The expectation in the Expect header cannot be met.",
  418: "The server refuses to brew coffee because it is a teapot.",
  421: "The request was directed at a server unable to produce a response.",
  422: "The request was well-formed but contained semantic errors.",
  423: "The requested resource is locked.",
  424: "The request failed due to a previous request failure.",
  425: "The server is unwilling to process a request that might be replayed.",
  426: "The client must upgrade to a different protocol.",
  428: "The request must be conditional.",
  429: "Too many requests have been sent in a given amount of time.",
  431: "The request headers are too large.",
  451: "The resource is unavailable for legal reasons.",
  500: "The server encountered an unexpected condition.",
  501: "The server does not support the functionality required.",
  502: "The server received an invalid response from an upstream server.",
  503: "The server is currently unavailable.",
  504: "The server did not receive a timely response from an upstream server.",
  505: "The HTTP version used in the request is not supported.",
  506: "The server has an internal configuration error.",
  507: "The server has insufficient storage to complete the request.",
  508: "The server detected an infinite loop while processing the request.",
  510: "Further extensions to the request are required.",
  511: "Network authentication is required to access this resource.",
};

const PROBLEM_DETAILS_MEMBERS: ReadonlySet<string> = new Set([
  "type",
  "status",
  "title",
  "detail",
  "instance",
]);

function defaultTitle(status: number): string {
  return (
    STATUS_TEXT[status as StatusCode] ??
    (status < 500 ? "Unknown Client Error" : "Unknown Server Error")
  );
}

function defaultDetail(status: number): string {
  return (
    DEFAULT_DETAILS[status] ??
    (status < 500 ? "A client error occurred." : "A server error occurred.")
  );
}

function isErrorStatus(status: unknown): status is number {
  return (
    typeof status === "number" &&
    Number.isInteger(status) &&
    status >= 400 &&
    status <= 599
  );
}

/** The data an {@link HttpError} is made from. Every member is optional. */
export interface HttpErrorOptions<
  Extensions extends object = Record<string, unknown>,
> {
  /** The HTTP status, an integer from 400 to 599. Defaults to 500. */
  status?: number;
  /**
   * The error's internal message, for logs. It becomes the public `detail`
   * only when the error is exposed and no `detail` is given.
   */
  message?: string;
  /** A short summary of the problem type. Defaults to the status's reason phrase. */
  title?: string;
  /**
   * The explanation sent to the client. Always public when given; otherwise
   * the message when exposed, else a generic sentence for the status.
   */
  detail?: string;
  /** A URI reference that identifies the problem type. */
  type?: string;
  /** A URI reference that identifies this occurrence of the problem. */
  instance?: string;
  /** Extra Problem Details members. Keys named after a standard member are not serialized. */
  extensions?: Extensions;
  /** Response headers. `content-type` defaults to `application/problem+json`. */
  headers?: Headers | Record<string, string>;
  /** Whether the message is safe to show the client. Defaults to `true` for 4xx and `false` for 5xx. */
  expose?: boolean;
  /** The error that caused this one, as on `Error`. */
  cause?: unknown;
}

/**
 * An RFC 9457 Problem Details object: the standard members plus any
 * extension members.
 */
export type ProblemDetails<
  Extensions extends object = Record<string, unknown>,
> = {
  type?: string;
  status?: number;
  title?: string;
  detail?: string;
  instance?: string;
} & Extensions;

function isProblemDetails(value: unknown): value is ProblemDetails {
  return (
    typeof value === "object" &&
    value !== null &&
    !Array.isArray(value) &&
    ["status", "title", "type"].some(
      (member) =>
        (value as Record<string, unknown>)[member] !== null &&
        (value as Record<string, unknown>)[member] !== undefined,
    )
  );
}

function stringOrUndefined(value: unknown): string | undefined {
  return typeof value === "string" && value !== "" ? value : undefined;
}

function fromProblemDetails<Extensions extends object>(
  problem: ProblemDetails,
  fallbackStatus?: number,
): HttpError<Extensions> {
  const { type, status, title, detail, instance, ...extensions } = problem;
  return new HttpError<Extensions>({
    status: isErrorStatus(status)
      ? status
      : isErrorStatus(fallbackStatus)
        ? fallbackStatus
        : 500,
    message: stringOrUndefined(detail),
    title: stringOrUndefined(title),
    type: stringOrUndefined(type),
    instance: stringOrUndefined(instance),
    extensions: extensions as Extensions,
  });
}

/**
 * An error with an HTTP status that serializes as RFC 9457 Problem Details.
 *
 * Throw it from a handler and turn it into a response with
 * {@link HttpError.getResponse}, or convert anything caught with
 * {@link HttpError.from}. Its `name` is its `title`, so logs read
 * `Not Found: No such user.`.
 *
 * @example
 * ```ts
 * import { HttpError } from "@udibo/http-error";
 *
 * throw new HttpError({
 *   status: 400,
 *   message: "Invalid input",
 *   type: "/errors/validation",
 *   extensions: { field: "email" },
 * });
 * ```
 */
export class HttpError<
  Extensions extends object = Record<string, unknown>,
> extends Error {
  /** The HTTP status, from 400 to 599. */
  status: number;
  /** A short summary of the problem type. */
  title: string;
  /** The explanation sent to the client; safe to render. */
  detail: string;
  /** A URI reference that identifies the problem type. */
  type?: string;
  /** A URI reference that identifies this occurrence of the problem. */
  instance?: string;
  /** Extra Problem Details members. */
  extensions: Extensions;
  /** The response headers, including `content-type`. */
  headers: Headers;
  /** Whether `message` is safe to show the client. */
  expose: boolean;

  /**
   * Creates an error from its data.
   *
   * @throws {RangeError} When `status` is not an integer from 400 to 599.
   */
  constructor(options: HttpErrorOptions<Extensions> = {}) {
    const status = options.status ?? 500;
    if (!isErrorStatus(status)) {
      throw new RangeError("invalid error status");
    }
    super(
      options.message ?? options.detail ?? "",
      "cause" in options ? { cause: options.cause } : undefined,
    );
    Object.defineProperty(this, "name", {
      configurable: true,
      enumerable: false,
      get(this: HttpError<Extensions>): string {
        return this.title;
      },
      set(this: HttpError<Extensions>, name: string): void {
        this.title = name;
      },
    });
    this.status = status;
    this.title = options.title || defaultTitle(status);
    this.expose = options.expose ?? status < 500;
    this.detail =
      options.detail ??
      (this.expose && options.message
        ? options.message
        : defaultDetail(status));
    if (options.type) this.type = options.type;
    if (options.instance) this.instance = options.instance;
    this.extensions = options.extensions ?? ({} as Extensions);
    this.headers = new Headers(options.headers);
    if (!this.headers.has("content-type")) {
      this.headers.set("content-type", "application/problem+json");
    }
  }

  /**
   * Converts anything caught into an `HttpError`.
   *
   * - An `HttpError` is returned as is.
   * - An `Error` with a numeric `status` (such as a framework's HTTP
   *   exception) keeps its status, message, cause, `expose`, `title`, `type`,
   *   `instance` and `extensions`. Its `detail` and `headers` are not copied,
   *   so nothing it carries reaches the client unless it is exposed.
   * - Any other `Error` becomes a 500 whose cause is that error.
   * - A Problem Details object becomes the error it describes; its `detail`
   *   becomes the message, which is public only when the error is exposed.
   * - A `Response` is parsed as Problem Details, asynchronously. Its body is
   *   decoded as strict UTF-8, allowing one leading byte-order mark. A body
   *   that is not valid UTF-8 or not Problem Details gives an unexposed error
   *   with the response's status (500 when that is not an error status).
   * - Anything else becomes a 500 whose cause is that value.
   */
  static from<Extensions extends object = Record<string, unknown>>(
    error: HttpError<Extensions> | ProblemDetails<Extensions>,
  ): HttpError<Extensions>;
  static from<Extensions extends object = Record<string, unknown>>(
    error: Response,
  ): Promise<HttpError<Extensions>>;
  static from(error: Error): HttpError;
  static from<Extensions extends object = Record<string, unknown>>(
    error: unknown,
  ): HttpError<Extensions>;
  static from<Extensions extends object = Record<string, unknown>>(
    error: unknown,
  ): HttpError<Extensions> | Promise<HttpError<Extensions>> {
    if (error instanceof HttpError) return error as HttpError<Extensions>;
    if (isHttpErrorLike(error)) {
      const status = isErrorStatus(error.status) ? error.status : 500;
      const source = error as unknown as Record<string, unknown>;
      return new HttpError<Extensions>({
        status,
        message: error.message,
        title: stringOrUndefined(source.title),
        type: stringOrUndefined(source.type),
        instance: stringOrUndefined(source.instance),
        expose: typeof source.expose === "boolean" ? source.expose : undefined,
        extensions:
          typeof source.extensions === "object" && source.extensions !== null
            ? (source.extensions as Extensions)
            : undefined,
        ...("cause" in error ? { cause: error.cause } : {}),
      });
    }
    if (error instanceof Error) {
      return new HttpError<Extensions>({
        status: 500,
        message: error.message,
        cause: error,
      });
    }
    if (error instanceof Response) return HttpError.fromResponse(error);
    if (isProblemDetails(error)) return fromProblemDetails(error);
    return new HttpError<Extensions>({
      status: 500,
      message: "unexpected error type",
      cause: error,
    });
  }

  private static async fromResponse<Extensions extends object>(
    response: Response,
  ): Promise<HttpError<Extensions>> {
    const unparsed = (message: string, cause: unknown): HttpError<Extensions> =>
      new HttpError<Extensions>({
        status: isErrorStatus(response.status) ? response.status : 500,
        message,
        expose: false,
        cause,
      });
    let body: unknown;
    try {
      body = JSON.parse(
        new TextDecoder("utf-8", { fatal: true }).decode(
          await response.arrayBuffer(),
        ),
      );
    } catch (parseError) {
      return unparsed("could not parse problem details response", parseError);
    }
    return isProblemDetails(body)
      ? fromProblemDetails<Extensions>(body, response.status)
      : unparsed("invalid problem details response", body);
  }

  /** The Problem Details object for this error, the JSON response body. */
  toJSON(): ProblemDetails<Extensions> {
    const json: Record<string, unknown> = {};
    if (this.type) json.type = this.type;
    json.status = this.status;
    json.title = this.title;
    json.detail = this.detail;
    if (this.instance) json.instance = this.instance;
    for (const [key, value] of Object.entries(this.extensions)) {
      if (!PROBLEM_DETAILS_MEMBERS.has(key)) {
        Object.defineProperty(json, key, {
          value,
          enumerable: true,
          writable: true,
          configurable: true,
        });
      }
    }
    return json as ProblemDetails<Extensions>;
  }

  /** A `Response` with this error's status, headers and Problem Details body. */
  getResponse(): Response {
    return new Response(JSON.stringify(this.toJSON()), {
      status: this.status,
      headers: this.headers,
    });
  }
}

/**
 * Whether `value` is an `HttpError` or another `Error` with a numeric
 * `status`, which {@link HttpError.from} keeps the status of.
 */
export function isHttpErrorLike<
  Extensions extends object = Record<string, unknown>,
>(
  value: unknown,
): value is HttpError<Extensions> | (Error & { status: number }) {
  return (
    value instanceof HttpError ||
    (value instanceof Error &&
      typeof (value as { status?: unknown }).status === "number")
  );
}
