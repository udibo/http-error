import { describe, expect, it } from "vitest";

import { STATUS_TEXT } from "./status.ts";

describe("status table", () => {
  it.each([
    [404, "Not Found"],
    [418, "I'm a teapot"],
    [413, "Content Too Large"],
    [500, "Internal Server Error"],
    [511, "Network Authentication Required"],
  ])("maps %i to %s", (code, text) => {
    expect(STATUS_TEXT[code]).toBe(text);
  });
});
