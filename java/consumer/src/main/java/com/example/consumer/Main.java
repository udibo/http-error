package com.example.consumer;

import com.udibo.httperror.HttpException;
import java.nio.charset.StandardCharsets;

/** Fails with a non-zero exit when the published artifact does not behave as documented. */
public final class Main {
  private Main() {}

  public static void main(String[] args) {
    HttpException error = HttpException.builder().status(404).message("No such user.").build();
    check(
        error.toJson().equals("{\"status\":404,\"title\":\"Not Found\",\"detail\":\"No such user.\"}"),
        error.toJson());
    HttpException parsed =
        HttpException.parse(
            503, "{\"status\":503,\"detail\":\"db down\"}".getBytes(StandardCharsets.UTF_8));
    check(!parsed.exposed() && !parsed.detail().contains("db"), parsed.detail());
    System.out.println("udibo-http-error consumer check passed");
  }

  private static void check(boolean ok, String message) {
    if (!ok) {
      throw new AssertionError(message);
    }
  }
}
