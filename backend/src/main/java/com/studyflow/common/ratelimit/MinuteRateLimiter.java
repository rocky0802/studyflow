package com.studyflow.common.ratelimit;

import java.util.ArrayDeque;
import java.util.Deque;

/** Process-local sliding-window limiter for outbound third-party API calls. */
public final class MinuteRateLimiter {
  private final int limit;
  private final Deque<Long> requests = new ArrayDeque<>();

  public MinuteRateLimiter(int limit) {
    this.limit = Math.max(1, limit);
  }

  public synchronized boolean tryAcquire(long nowMillis) {
    long cutoff = nowMillis - 60_000L;
    while (!requests.isEmpty() && requests.peekFirst() <= cutoff) requests.removeFirst();
    if (requests.size() >= limit) return false;
    requests.addLast(nowMillis);
    return true;
  }
  public synchronized boolean idle(long nowMillis){return requests.isEmpty()||requests.peekLast()<=nowMillis-60000;}
}
