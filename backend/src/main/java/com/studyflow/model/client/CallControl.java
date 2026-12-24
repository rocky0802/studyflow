package com.studyflow.model.client;

import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;

public final class CallControl {
  private final AtomicBoolean cancelled = new AtomicBoolean();
  private Runnable abort = () -> {};
  private volatile Integer httpStatus;
  public void recordStatus(int status) { httpStatus=status; }
  public Integer httpStatus() { return httpStatus; }
  public synchronized void bind(Runnable action) { abort = action; if (cancelled.get()) action.run(); }
  public synchronized void cancel() { cancelled.set(true); abort.run(); }
  public boolean cancelled() { return cancelled.get(); }
  public void check() { if (cancelled()) throw new CancellationException(); }
}
