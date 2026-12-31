package com.studyflow.mail;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.List;

public final class MailDtos {
  private MailDtos() {}
  public record AccountInput(String id, @NotBlank String provider, @Email @NotBlank String emailAddress,
      String displayName, String username, String credential, @NotBlank String imapHost,
      @Positive int imapPort, @NotBlank String imapEncryption, @NotBlank String smtpHost,
      @Positive int smtpPort, @NotBlank String smtpEncryption) {}
  public record SendInput(@NotBlank String accountId, @NotNull List<@Email String> to,
      List<@Email String> cc, @NotBlank String subject, @NotBlank String textBody,
      List<String> attachmentIds) {}
  public record FlagInput(boolean flagged) {}
}
