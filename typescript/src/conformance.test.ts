import { readFileSync } from "node:fs";

import { describe, expect, it } from "vitest";

import { HttpError, type HttpErrorOptions } from "./mod.ts";

interface SerializeCase {
  name: string;
  input: HttpErrorOptions;
  expected?: {
    status: number;
    expose: boolean;
    headers: Record<string, string>;
    body: Record<string, unknown>;
  };
  error?: "invalid status";
}

interface ParseCase {
  name: string;
  input: { status: number; body: string };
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

describe("problem-details vectors: serialize", () => {
  it.each(vectors.serialize.filter((vector) => vector.expected))(
    "$name",
    async ({ input, expected }) => {
      const error = new HttpError(input);
      const response = error.getResponse();
      expect({
        status: response.status,
        expose: error.expose,
        headers: Object.fromEntries(response.headers),
        body: await response.json(),
      }).toEqual(expected);
    },
  );

  it.each(vectors.serialize.filter((vector) => vector.error))(
    "$name",
    ({ input }) => {
      expect(() => new HttpError(input)).toThrow(RangeError);
    },
  );
});

describe("problem-details vectors: parse", () => {
  it.each(vectors.parse)("$name", async ({ input, expected }) => {
    const error = await HttpError.from(
      new Response(input.body, { status: input.status }),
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
