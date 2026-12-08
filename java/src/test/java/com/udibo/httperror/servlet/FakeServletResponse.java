package com.udibo.httperror.servlet;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A recording {@link HttpServletResponse} for tests, built on a dynamic proxy. */
public final class FakeServletResponse {
  private int status = 200;
  private boolean committed;
  private int contentLength = -1;
  private final Map<String, List<String>> headers = new LinkedHashMap<>();
  private final ByteArrayOutputStream body = new ByteArrayOutputStream();

  private final ServletOutputStream out =
      new ServletOutputStream() {
        @Override
        public boolean isReady() {
          return true;
        }

        @Override
        public void setWriteListener(WriteListener listener) {}

        @Override
        public void write(int b) {
          body.write(b);
        }
      };

  /** Marks the response committed, as a container does once it sends the status line. */
  public FakeServletResponse commit() {
    committed = true;
    return this;
  }

  /** Records a header before the error is written, as an earlier filter would. */
  public FakeServletResponse preset(String name, String value) {
    headers.computeIfAbsent(name, k -> new ArrayList<>()).add(value);
    body.writeBytes("stale".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    return this;
  }

  public HttpServletResponse proxy() {
    return (HttpServletResponse)
        Proxy.newProxyInstance(
            HttpServletResponse.class.getClassLoader(),
            new Class<?>[] {HttpServletResponse.class},
            (self, method, args) ->
                switch (method.getName()) {
                  case "isCommitted" -> committed;
                  case "resetBuffer" -> {
                    body.reset();
                    yield null;
                  }
                  case "setStatus" -> {
                    status = (Integer) args[0];
                    yield null;
                  }
                  case "setHeader" -> {
                    List<String> values = new ArrayList<>();
                    values.add((String) args[1]);
                    headers.put((String) args[0], values);
                    yield null;
                  }
                  case "addHeader" -> {
                    headers
                        .computeIfAbsent((String) args[0], k -> new ArrayList<>())
                        .add((String) args[1]);
                    yield null;
                  }
                  case "setContentLength" -> {
                    contentLength = (Integer) args[0];
                    yield null;
                  }
                  case "getOutputStream" -> out;
                  default -> throw new UnsupportedOperationException(method.getName());
                });
  }

  public int status() {
    return status;
  }

  public int contentLength() {
    return contentLength;
  }

  public Map<String, List<String>> headers() {
    return headers;
  }

  public byte[] body() {
    return body.toByteArray();
  }
}
