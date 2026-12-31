package com.studyflow.mail;

import java.time.Instant;
import java.util.List;

public final class MailViews {
  private MailViews() {}
  public record Account(String id, String provider, String emailAddress, String displayName,
      String username, String imapHost, int imapPort, String imapEncryption, String smtpHost,
      int smtpPort, String smtpEncryption, String connectionStatus, String lastError,
      Instant lastConnectedAt, boolean isDefault) {}
  public record ConnectionResult(boolean success, String message, Long latencyMs) {}
  public record ConnectionCheck(ConnectionResult imap, ConnectionResult smtp) {}
  public record Attachment(String id, String fileName, String contentType, long size) {}
  public record Message(String id, String accountId, String folder, String fromName,
      String fromEmail, List<String> to, List<String> cc, String subject, String textBody,
      String htmlBody, String preview, Instant receivedAt, Instant sentAt, boolean unread,
      boolean flagged, boolean hasAttachments, List<Attachment> attachments, String sendStatus,
      String errorMessage) {}
  public record Page(List<Message> items, int page, int pageSize, long total, boolean hasNext) {}
  public record SendResult(String sendStatus, String errorMessage, String messageId) {
    public SendResult(String status,String error){this(status,error,null);}
  }
  public record SyncResult(int added, int updated, int skipped) {}
  public record Upload(String id, String fileName, long size, String contentType) {}
}
