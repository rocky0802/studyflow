package com.studyflow.auth;

import java.security.SecureRandom;
import java.util.function.IntUnaryOperator;

/** Generates candidate identifiers. studyflow_users.id remains the uniqueness authority. */
public final class UserIdGenerator {
  public static final long MIN_ID = 100_000_000L;
  public static final long MAX_ID = 999_999_999L;
  private static final int ID_RANGE = 900_000_000;
  private static final SecureRandom RANDOM = new SecureRandom();

  private final IntUnaryOperator random;

  public UserIdGenerator() { this(RANDOM::nextInt); }

  UserIdGenerator(IntUnaryOperator random) { this.random = random; }

  public long nextId() { return MIN_ID + random.applyAsInt(ID_RANGE); }
}
