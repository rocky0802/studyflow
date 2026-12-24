package com.studyflow.user;

import java.time.Instant;

public record UserProfileView(String id, String username, String email, String avatarUrl, String bio,
                              boolean emailVerified, String role, String status, Instant createdAt,
                              Instant updatedAt, Instant lastLoginAt) {
  public static UserProfileView from(UserAccount user) {
    String avatar = user.avatarKey() == null ? null : "/api/users/me/avatar/" + user.avatarKey();
    return new UserProfileView(Long.toString(user.id()), user.username(), user.email(), avatar,
        user.bio() == null ? "" : user.bio(), user.emailVerified(), user.role(), user.status(),
        user.createdAt(), user.updatedAt(), user.lastLoginAt());
  }
}
