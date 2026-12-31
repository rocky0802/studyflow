package com.studyflow.notification.dto;

import jakarta.validation.constraints.*;
import java.util.*;

public final class NotificationRequests {
  public record Batch(@NotEmpty @Size(max=100) List<@NotBlank @Size(max=36) String> ids) {}
  public record Filter(@Min(1) @Max(100000) Integer page,@Min(1) @Max(100) Integer pageSize,
                       @Size(max=40) String type,Boolean read,@Size(max=120) String keyword,
                       @Pattern(regexp="info|success|warning|error|security|") String level) {
    public Filter { if(page==null) page=1;if(pageSize==null) pageSize=10; }
  }
  public record Preferences(Boolean inApp,Boolean browser,Boolean sound,Boolean email,Boolean qqBot,
      @Size(max=36) String accountId,@Email @Size(max=254) String recipient,@Size(max=36) String botId,
      Boolean quiet,@Pattern(regexp="[0-2]\\d:[0-5]\\d") String start,@Pattern(regexp="[0-2]\\d:[0-5]\\d") String end,
      @Size(max=64) String timezone,@Size(max=50) Map<String,@NotNull Boolean> events) {}
  public record Test(@NotBlank String channel) {}
}
