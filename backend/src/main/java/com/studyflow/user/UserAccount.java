package com.studyflow.user;

import java.time.Instant;

public record UserAccount(long id, String username, String email, String passwordHash,
                          String avatarKey, String bio, boolean emailVerified, String role,
                          String status, Instant createdAt, Instant updatedAt, Instant lastLoginAt) {
  public boolean active() { return "ACTIVE".equals(status); }
}
