package com.studyflow.common;

import java.net.http.HttpClient;
import java.time.Duration;

/** Optional integrations must not open JDK selector sockets during bean construction. */
public final class LazyHttpClient {
  private final Duration timeout;
  private HttpClient client;

  public LazyHttpClient(Duration timeout) { this.timeout=timeout; }

  public synchronized HttpClient get() {
    if(client==null) client=HttpClient.newBuilder().connectTimeout(timeout).build();
    return client;
  }
}
