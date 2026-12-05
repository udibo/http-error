import { readFileSync } from "node:fs";

import { describe, expect, it } from "vitest";

import { HttpError, type HttpErrorOptions } from "./mod.ts";

type VectorHeaders = Record<string, string | string[]>;

interface SerializeCase {
  name: string;
  input: Omit<HttpErrorOptions, "headers"> & { headers?: VectorHeaders };
  expected?: {
    status: number;
    expose: boolean;
    headers: VectorHeaders;
    body: Record<string, unknown>;
  };
  error?: "invalid status";
}

interface ParseCase {
  name: string;
  input: { status: number } & ({ body: string } | { body_hex: string });
  expected: {
    status: number;
    expose: boolean;
    title: string;
    detail: string;
    type?: string;
    instance?: string;
    extensions: Record<string, unknown>;
  };
}

const vectors = JSON.parse(
  readFileSync(
    new URL("../../conformance/vectors/problem-details.json", import.meta.url),
    "utf8",
  ),
) as {
  serialize: SerializeCase[];
  parse: ParseCase[];
  defaults: { status: number; title: string; detail: string }[];
};

function toOptions({
  headers,
  ...input
}: SerializeCase["input"]): HttpErrorOptions {
  if (headers === undefined) return input;
  const fields = new Headers();
  for (const [name, value] of Object.entries(headers)) {
    for (const item of typeof value === "string" ? [value] : value) {
      fields.append(name, item);
    }
  }
  return { ...input, headers: fields };
}

function fromHeaders(headers: Headers): VectorHeaders {
  const fields: VectorHeaders = {};
  for (const [name, value] of headers) {
    const previous = fields[name];
    fields[name] =
      previous === undefined
        ? value
        : [...(typeof previous === "string" ? [previous] : previous), value];
  }
  return fields;
}

describe("problem-details vectors: serialize", () => {
  it.each(vectors.serialize.filter((vector) => vector.expected))(
    "$name",
    async ({ input, expected }) => {
      const error = new HttpError(toOptions(input));
      const response = error.getResponse();
      expect({
        status: response.status,
        expose: error.expose,
        headers: fromHeaders(response.headers),
        body: await response.json(),
      }).toEqual(expected);
    },
  );

  it.each(vectors.serialize.filter((vector) => vector.error))(
    "$name",
    ({ input }) => {
      expect(() => new HttpError(toOptions(input))).toThrow(RangeError);
    },
  );
});

function responseBody(
  input: ParseCase["input"],
): string | Uint8Array<ArrayBuffer> {
  return "body" in input
    ? input.body
    : new Uint8Array(Buffer.from(input.body_hex, "hex"));
}

describe("problem-details vectors: parse", () => {
  it.each(vectors.parse)("$name", async ({ input, expected }) => {
    const error = await HttpError.from(
      new Response(responseBody(input), { status: input.status }),
    );
    expect({
      status: error.status,
      expose: error.expose,
      title: error.title,
      detail: error.detail,
      ...(error.type === undefined ? {} : { type: error.type }),
      ...(error.instance === undefined ? {} : { instance: error.instance }),
      extensions: error.extensions,
    }).toEqual(expected);
  });
});

describe("problem-details vectors: defaults", () => {
  it("covers every error status", () => {
    expect(vectors.defaults.map(({ status }) => status)).toEqual(
      Array.from({ length: 200 }, (_, index) => 400 + index),
    );
  });

  it("gives every status its default title and detail", () => {
    expect(
      vectors.defaults.map(({ status }) => {
        const { title, detail } = new HttpError({ status, expose: false });
        return { status, title, detail };
      }),
    ).toEqual(vectors.defaults);
  });
});
