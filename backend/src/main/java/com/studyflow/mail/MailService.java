package com.studyflow.mail;
import com.studyflow.logging.Events;

import com.studyflow.notification.event.*;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.auth.UserIdGenerator;
import com.studyflow.common.ApiException;
import com.studyflow.model.service.SecretCipher;
import jakarta.mail.Address;
import jakarta.mail.Flags;
import jakarta.mail.Folder;
import jakarta.mail.Message;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.Transport;
import jakarta.mail.UIDFolder;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import jakarta.mail.search.FlagTerm;
import org.eclipse.angus.mail.imap.IMAPStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

@Service
public class MailService {
  @org.springframework.beans.factory.annotation.Autowired private org.springframework.context.ApplicationEventPublisher publisher;
  private static final int MAX_ATTACHMENT_BYTES = 5 * 1024 * 1024;
  private static final int MAX_ATTACHMENTS_PER_MESSAGE = 20;
  private final JdbcTemplate jdbc;
  private final ObjectMapper json;
  private final MailCredentialCipher cipher;
  private final SecretCipher modelCipher;
  private final SecretCipher previousMailCipher;
  private final MailServerAddressPolicy serverAddressPolicy;
  private final UserIdGenerator ids;
  private final Path storage;
  private final Map<Long, ReentrantLock> syncLocks = new ConcurrentHashMap<>();
  private static final TypeReference<List<String>> STRINGS = new TypeReference<>() {};
  private static final RowMapper<MailViews.Account> ACCOUNT = (r, n) -> new MailViews.Account(
      String.valueOf(r.getLong("id")), r.getString("provider"), r.getString("email"),
      r.getString("display_name"), r.getString("login_username"), r.getString("imap_host"), r.getInt("imap_port"),
      r.getString("imap_encryption"), r.getString("smtp_host"), r.getInt("smtp_port"), r.getString("smtp_encryption"),
      r.getString("connection_status"), r.getString("last_error"), timestamp(r.getTimestamp("last_sync_at")),
      r.getBoolean("is_default"));

  public MailService(JdbcTemplate jdbc, ObjectMapper json, MailCredentialCipher cipher, SecretCipher modelCipher,
      MailServerAddressPolicy serverAddressPolicy, UserIdGenerator ids,
      @Value("${STUDYFLOW_MAIL_ENCRYPTION_KEY:}") String previousMailKey,
      @Value("${studyflow.mail.storage-directory:./data/mail}") String directory) {
    this.jdbc = jdbc; this.json = json; this.cipher = cipher; this.modelCipher = modelCipher;
    this.previousMailCipher = new SecretCipher(previousMailKey);
    this.serverAddressPolicy = serverAddressPolicy;
    this.ids = ids; this.storage = Path.of(directory).toAbsolutePath().normalize();
  }

  public List<MailViews.Account> accounts(long user) {
    return jdbc.query("SELECT * FROM studyflow_mail_accounts WHERE user_id=? ORDER BY is_default DESC,email", ACCOUNT, user);
  }

  @Transactional public MailViews.Account saveAccount(long user, String id, MailDtos.AccountInput input) {
    validateServer(input.imapHost(), input.imapPort()); validateServer(input.smtpHost(), input.smtpPort());
    validateEncryption(input.imapEncryption()); validateEncryption(input.smtpEncryption());
    if (!List.of("qq", "163", "126", "gmail", "outlook", "custom").contains(input.provider().toLowerCase(Locale.ROOT))) throw ApiException.invalid("邮箱服务商不受支持");
    String username = input.username() == null || input.username().isBlank() ? input.emailAddress() : input.username().trim();
    if (id == null) {
      long accountId = id();
      String credential = requiredCredential(input.credential());
      jdbc.update("INSERT INTO studyflow_mail_accounts(id,user_id,provider,email,display_name,login_username,credential_encrypted,imap_host,imap_port,imap_encryption,smtp_host,smtp_port,smtp_encryption,connection_status) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,'unknown')",
          accountId,user,input.provider(),input.emailAddress().trim().toLowerCase(Locale.ROOT),limit(input.displayName(),100),username,
          cipher.encrypt(credential, binding(user, accountId)),input.imapHost().trim(),input.imapPort(),input.imapEncryption().toLowerCase(Locale.ROOT),input.smtpHost().trim(),input.smtpPort(),input.smtpEncryption().toLowerCase(Locale.ROOT));
      if (accounts(user).size() == 1) jdbc.update("UPDATE studyflow_mail_accounts SET is_default=TRUE WHERE id=?", accountId);
      return account(user, accountId);
    }
    long accountId = parseId(id); MailViews.Account old = account(user, accountId);
    String encrypted = input.credential() == null || input.credential().isBlank() ? credentialEncrypted(user, accountId) : cipher.encrypt(input.credential(), binding(user, accountId));
    jdbc.update("UPDATE studyflow_mail_accounts SET provider=?,email=?,display_name=?,login_username=?,credential_encrypted=?,imap_host=?,imap_port=?,imap_encryption=?,smtp_host=?,smtp_port=?,smtp_encryption=?,connection_status='unknown',last_error=NULL,updated_at=CURRENT_TIMESTAMP(3) WHERE id=? AND user_id=?",
        input.provider(),input.emailAddress().trim().toLowerCase(Locale.ROOT),limit(input.displayName(),100),username,encrypted,input.imapHost().trim(),input.imapPort(),input.imapEncryption().toLowerCase(Locale.ROOT),input.smtpHost().trim(),input.smtpPort(),input.smtpEncryption().toLowerCase(Locale.ROOT),accountId,user);
    return account(user, accountId);
  }

  public void deleteAccount(long user, String id) { jdbc.update("DELETE FROM studyflow_mail_accounts WHERE user_id=? AND id=?", user, parseId(id)); }
  public void setDefault(long user, String id) { long account = parseId(id); account(user, account); jdbc.update("UPDATE studyflow_mail_accounts SET is_default=(id=?) WHERE user_id=?", account,user); }
  public MailViews.Account account(long user, long id) { return jdbc.query("SELECT * FROM studyflow_mail_accounts WHERE user_id=? AND id=?", ACCOUNT,user,id).stream().findFirst().orElseThrow(ApiException::missing); }

  public MailViews.ConnectionCheck test(long user, String accountId, MailDtos.AccountInput input) {
    validateServer(input.imapHost(), input.imapPort()); validateServer(input.smtpHost(), input.smtpPort());
    validateEncryption(input.imapEncryption()); validateEncryption(input.smtpEncryption());
    String credential;
    if (accountId != null && !accountId.isBlank()) {
      long id = parseId(accountId);
      account(user, id);
      credential = input.credential() == null || input.credential().isBlank()
          ? credential(user, id) : input.credential();
    } else {
      credential = requiredCredential(input.credential());
    }
    long started = System.currentTimeMillis(); MailViews.ConnectionResult imap = testImap(input, credential);
    MailViews.ConnectionResult smtp = testSmtp(input, credential);
    Events.info("mail","connection_test","ms",System.currentTimeMillis()-started,"imap",imap.success(),"smtp",smtp.success());
    if (accountId != null && !accountId.isBlank()) {
      long id = parseId(accountId);
      boolean connected = imap.success() && smtp.success();
      String lastError = connected ? null : limit(
          (imap.success() ? "" : imap.message()) + (imap.success() || smtp.success() ? "" : "；")
              + (smtp.success() ? "" : smtp.message()), 500);
      jdbc.update("UPDATE studyflow_mail_accounts SET connection_status=?,last_error=?,updated_at=CURRENT_TIMESTAMP(3) WHERE id=? AND user_id=?",
          connected ? "connected" : "failed", lastError, id, user);
    }
    return new MailViews.ConnectionCheck(imap, smtp);
  }

  public MailViews.SyncResult sync(long user, String id) {
    long accountId = parseId(id); MailViews.Account view = account(user, accountId);
    ReentrantLock lock = syncLocks.computeIfAbsent(accountId, ignored -> new ReentrantLock());
    if (!lock.tryLock()) throw new ApiException(409, "MAIL_SYNC_IN_PROGRESS", "该邮箱正在同步，请稍后重试");
    try { return syncLocked(user, accountId, view); } finally { lock.unlock(); }
  }

  public MailViews.Page messages(long user, String folder, String account, String keyword, boolean flagged, int page, int pageSize) {
    return messages(user,folder,account,keyword,flagged,false,page,pageSize);
  }

  public MailViews.Page messages(long user, String folder, String account, String keyword, boolean flagged, boolean unread, int page, int pageSize) {
    long accountId = parseId(account); account(user, accountId); page = Math.max(1,page); pageSize = Math.min(50,Math.max(1,pageSize));
    String type = "sent".equalsIgnoreCase(folder) ? "SENT" : "INBOX";
    StringBuilder where = new StringBuilder(" WHERE user_id=? AND account_id=?");
    List<Object> args = new ArrayList<>(List.of(user, accountId));
    if(unread) where.append(" AND is_read=FALSE");
    if ("flagged".equalsIgnoreCase(folder)) {
      where.append(" AND is_starred=TRUE");
    } else {
      where.append(" AND folder_type=?");
      args.add(type);
      if (flagged) where.append(" AND is_starred=TRUE");
    }
    if (keyword != null && !keyword.isBlank()) { where.append(" AND (subject LIKE ? OR sender_email LIKE ? OR preview LIKE ?)"); String term="%"+keyword.trim()+"%"; args.add(term);args.add(term);args.add(term); }
    long total = jdbc.queryForObject("SELECT COUNT(*) FROM studyflow_mail_messages"+where,args.toArray(),Long.class);
    args.add(pageSize);
    args.add((long) (page - 1) * pageSize);
    List<MailViews.Message> rows = jdbc.query("SELECT * FROM studyflow_mail_messages"+where+" ORDER BY COALESCE(received_at,sent_at,created_at) DESC,id DESC LIMIT ? OFFSET ?", args.toArray(), this::message);
    return new MailViews.Page(rows,page,pageSize,total,(long)page*pageSize<total);
  }

  public MailViews.Message message(long user, String id) { return jdbc.query("SELECT * FROM studyflow_mail_messages WHERE user_id=? AND id=?", this::message,user,parseId(id)).stream().findFirst().orElseThrow(ApiException::missing); }
  public void read(long user, String id) { updateRemoteFlag(user, id, Flags.Flag.SEEN, true); }
  public void flag(long user, String id, boolean flagged) { updateRemoteFlag(user, id, Flags.Flag.FLAGGED, flagged); }

  public MailViews.SendResult send(long user, MailDtos.SendInput input) {
    long start=System.nanoTime();
    long accountId = parseId(input.accountId()); MailViews.Account account = account(user, accountId); String credential = credential(user, accountId);
    if (input.to() == null || input.to().isEmpty()) throw ApiException.invalid("至少填写一个收件人");
    try {
      validateServer(account.smtpHost(), account.smtpPort());
      List<FileAttachment> files = input.attachmentIds() == null ? List.of()
          : input.attachmentIds().stream().map(attachmentId -> unattachedAttachment(user, attachmentId)).toList();
      JavaMailSenderImpl sender = smtp(account, credential); MimeMessage mail = sender.createMimeMessage();
      var helper = new org.springframework.mail.javamail.MimeMessageHelper(mail, true, "UTF-8");
      helper.setFrom(account.emailAddress(), account.displayName().isBlank()?account.emailAddress():account.displayName()); helper.setTo(input.to().toArray(String[]::new));
      if (input.cc()!=null&&!input.cc().isEmpty()) helper.setCc(input.cc().toArray(String[]::new)); helper.setSubject(input.subject().trim()); helper.setText(input.textBody(),false);
      for (FileAttachment file : files) helper.addAttachment(file.fileName(), new org.springframework.core.io.FileSystemResource(file.path()), file.contentType());
      sender.send(mail);
      Events.info("mail","smtp_accepted","ms",Events.ms(start));
      try {
        long messageId=id();
        jdbc.update("INSERT INTO studyflow_mail_messages(id,user_id,account_id,message_id,folder_type,subject,sender_name,sender_email,recipients,cc_recipients,content_text,preview,is_read,is_starred,has_attachment,status,sent_at) VALUES(?,?,?,?,?,?,?,?,?,?,?, ?,TRUE,FALSE,?, 'SENT',CURRENT_TIMESTAMP(3))",messageId,user,accountId,mail.getMessageID(),"SENT",input.subject(),account.displayName(),account.emailAddress(),json.writeValueAsString(input.to()),json.writeValueAsString(input.cc()==null?List.of():input.cc()),input.textBody(),preview(input.textBody()),!files.isEmpty());
        for (String attachmentId : input.attachmentIds() == null ? List.<String>of() : input.attachmentIds()) {
          jdbc.update("UPDATE studyflow_mail_attachments SET message_id=? WHERE user_id=? AND id=? AND message_id IS NULL", messageId, user, parseId(attachmentId));
        }
        return new MailViews.SendResult("sent",null,String.valueOf(messageId));
      } catch (Exception persistenceFailure) {
        Events.error("mail","sent_record_failed",persistenceFailure,"ms",Events.ms(start));
        return new MailViews.SendResult("pending", "SMTP 已接受邮件，但本地发送记录未能保存（"
            + safeMailMessage(persistenceFailure) + "）。请勿直接重试，以免重复发送。");
      }
    } catch (Exception e) {
      Events.error("mail","send_failed",e,"ms",Events.ms(start));
      mailError(user,accountId,e,NoticeKind.MAIL_FAILED);
      return new MailViews.SendResult("failed",safeMailMessage(e));
    }
  }

  private void mailError(long user,long account,Exception e,NoticeKind fallback) {
    var kind=e instanceof jakarta.mail.AuthenticationFailedException || e instanceof org.springframework.mail.MailAuthenticationException
        ?NoticeKind.MAIL_AUTH:fallback;
    publisher.publishEvent(new Notice(user,kind,String.valueOf(account),account+":"+System.currentTimeMillis()/600000));
  }

  public enum Submission { ACCEPTED, NOT_CONNECTED, REJECTED, UNCERTAIN }
  /** Do not call the interactive send path: delivery errors must never recursively notify. */
  public Submission submitNotification(long user,String accountId,String recipient,String title,String body) {
    boolean submitting=false;
    try {
      long id=parseId(accountId);var account=account(user,id);
      validateServer(account.smtpHost(),account.smtpPort());
      var sender=smtp(account,credential(user,id));var message=sender.createMimeMessage();
      message.setFrom(new InternetAddress(account.emailAddress(),"StudyFlow"));
      message.setRecipient(Message.RecipientType.TO,new InternetAddress(recipient,true));
      message.setSubject("【StudyFlow】"+title,"UTF-8");message.setText(body,"UTF-8");
      message.setHeader("X-StudyFlow-Notification","1");
      submitting=true;sender.send(message);return Submission.ACCEPTED;
    } catch(org.springframework.mail.MailAuthenticationException e) { Events.warn("security","smtp_auth_failed",e);return Submission.REJECTED; }
    catch(Exception e) {
      Events.warn("mail","notification_failed",e,"phase",submitting?"submit":"prepare");
      if(!submitting) return Submission.REJECTED;
      for(Throwable t=e;t!=null;t=t.getCause()) {
        if(t instanceof java.net.ConnectException || t instanceof java.net.UnknownHostException) return Submission.NOT_CONNECTED;
        if(t instanceof jakarta.mail.SendFailedException) return Submission.REJECTED;
      }
      return Submission.UNCERTAIN;
    }
  }

  public MailViews.Upload upload(long user, MultipartFile upload) {
    if (upload == null || upload.isEmpty() || upload.getSize()>5*1024*1024) throw ApiException.invalid("附件不能为空且不能超过 5MB");
    Path path = storage.resolve(String.valueOf(user)).resolve(UUID.randomUUID().toString());
    try {
      Files.createDirectories(path.getParent());
      upload.transferTo(path);
      long attachmentId = numericId();
      String name = safeName(upload.getOriginalFilename());
      jdbc.update("INSERT INTO studyflow_mail_attachments(id,user_id,file_name,content_type,file_size,storage_key) VALUES(?,?,?,?,?,?)", attachmentId, user, name, upload.getContentType(), upload.getSize(), path.toString());
      return new MailViews.Upload(String.valueOf(attachmentId), name, upload.getSize(), upload.getContentType());
    } catch (Exception e) {
      try { Files.deleteIfExists(path); } catch (Exception ignored) { }
      throw new ApiException(500, "MAIL_ATTACHMENT_FAILED", "附件保存失败",e);
    }
  }

  public record Download(String name,String contentType,Path path) {}
  public Download download(long user,String id) { var a=attachment(id,user); return new Download(a.fileName(),a.contentType(),a.path()); }

  private MailViews.SyncResult syncLocked(long user,long accountId,MailViews.Account account) {
    long start=System.nanoTime();
    String credential = credential(user, accountId);
    Store store = null;
    try {
      store = imapStore(account, credential);
      MailViews.SyncResult inbox = syncFolder(user, accountId, store.getFolder("INBOX"), "INBOX", "INBOX");
      String sentName = findSentFolder(store.getDefaultFolder());
      MailViews.SyncResult sent = sentName == null ? new MailViews.SyncResult(0, 0, 0)
          : syncFolder(user, accountId, store.getFolder(sentName), sentName, "SENT");
      jdbc.update("UPDATE studyflow_mail_accounts SET connection_status='connected',last_sync_at=CURRENT_TIMESTAMP(3),last_error=NULL,updated_at=CURRENT_TIMESTAMP(3) WHERE id=? AND user_id=?", accountId, user);
      Events.info("mail","imap_synced","ms",Events.ms(start),"count",inbox.added()+sent.added());
      return new MailViews.SyncResult(inbox.added() + sent.added(), inbox.updated() + sent.updated(), inbox.skipped() + sent.skipped());
    } catch (Exception e) {
      Events.warn("mail","imap_sync_failed",e,"ms",Events.ms(start));
      jdbc.update("UPDATE studyflow_mail_accounts SET connection_status='failed',last_error=? WHERE id=? AND user_id=?", safeMailMessage(e), accountId, user);
      mailError(user,accountId,e,NoticeKind.MAIL_CONNECTION);
      throw mailFailure(e, "邮件同步失败");
    } finally {
      try { if (store != null && store.isConnected()) store.close(); } catch (Exception ignored) { }
    }
  }

  private MailViews.SyncResult syncFolder(long user, long accountId, Folder folder, String folderName, String folderType) throws Exception {
    if (!folder.exists() || (folder.getType() & Folder.HOLDS_MESSAGES) == 0) return new MailViews.SyncResult(0, 0, 0);
    folder.open(Folder.READ_ONLY);
    try {
      UIDFolder uids = (UIDFolder) folder;
      long validity = uids.getUIDValidity();
      jdbc.update("DELETE FROM studyflow_mail_messages WHERE account_id=? AND remote_folder=? AND remote_uid IS NOT NULL AND uid_validity<>?", accountId, folderName, validity);
      Long lastUid = jdbc.queryForObject("SELECT MAX(remote_uid) FROM studyflow_mail_messages WHERE account_id=? AND remote_folder=? AND uid_validity=?", Long.class, accountId, folderName, validity);
      boolean inbox="INBOX".equals(folderType);
      long next=uids.getUIDNext();
      if(next<1||validity<1) throw new jakarta.mail.MessagingException("UID metadata unavailable");
      Long watermark=inbox?jdbc.queryForObject("SELECT CASE WHEN inbox_validity=? THEN inbox_watermark END FROM studyflow_mail_accounts WHERE user_id=? AND id=?",Long.class,validity,user,accountId):null;
      long firstUid=inbox?(watermark==null?Math.max(1,next-50):watermark+1):lastUid==null?Math.max(1,next-50):lastUid+1;
      long endUid=Math.min(next-1,firstUid+49);
      Message[] recent=firstUid>=next?new Message[0]:uids.getMessagesByUID(firstUid,endUid);
      int added = 0, updated = 0, skipped = 0;
      for (Message remote : recent) {
        long uid = uids.getUID(remote);
        if (uid <= 0) { skipped++; continue; }
        var existing = jdbc.queryForList("SELECT id FROM studyflow_mail_messages WHERE account_id=? AND remote_folder=? AND uid_validity=? AND remote_uid=?", accountId, folderName, validity, uid);
        if (!existing.isEmpty()) {
          jdbc.update("UPDATE studyflow_mail_messages SET is_read=?,is_starred=?,updated_at=CURRENT_TIMESTAMP(3) WHERE id=?", remote.isSet(Flags.Flag.SEEN), remote.isSet(Flags.Flag.FLAGGED), existing.get(0).get("id"));
          updated++;
          continue;
        }
        Parsed parsed = parse(remote);
        if ("SENT".equals(folderType) && parsed.messageId() != null) {
          int linked = jdbc.update("UPDATE studyflow_mail_messages SET remote_uid=?,uid_validity=?,remote_folder=?,is_read=?,is_starred=?,updated_at=CURRENT_TIMESTAMP(3) WHERE account_id=? AND user_id=? AND folder_type='SENT' AND message_id=? AND remote_uid IS NULL", uid, validity, folderName, remote.isSet(Flags.Flag.SEEN), remote.isSet(Flags.Flag.FLAGGED), accountId, user, parsed.messageId());
          if (linked > 0) { updated++; continue; }
        }
        long localId=id();
        boolean notify=inbox&&watermark!=null&&uid>watermark&&remote.getHeader("X-StudyFlow-Notification")==null;
        saveRemote(localId, user, accountId, uid, validity, folderName, folderType, parsed);
        if(notify) publisher.publishEvent(new Notice(user,NoticeKind.MAIL_NEW,String.valueOf(localId),accountId+":INBOX:"+validity+":"+uid));
        added++;
      }
      if(inbox) jdbc.update("UPDATE studyflow_mail_accounts SET inbox_validity=?,inbox_watermark=? WHERE user_id=? AND id=?",
          validity,watermark==null?next-1:Math.max(watermark,endUid),user,accountId);
      return new MailViews.SyncResult(added, updated, skipped);
    } finally {
      if (folder.isOpen()) folder.close(false);
    }
  }

  private String findSentFolder(Folder root) throws Exception {
    List<Folder> folders = new ArrayList<>(List.of(root.list("*")));
    List<String> names = new ArrayList<>();
    for (int index = 0; index < folders.size() && index < 200; index++) {
      Folder candidate = folders.get(index);
      if ((candidate.getType() & Folder.HOLDS_FOLDERS) != 0) folders.addAll(List.of(candidate.list("*")));
      String lower = candidate.getFullName().toLowerCase(Locale.ROOT);
      if (List.of("sent", "sent items", "sent messages", "sent mail", "已发送", "已发送邮件").stream().anyMatch(lower::endsWith)) names.add(candidate.getFullName());
    }
    return names.stream().findFirst().orElse(null);
  }

  private void updateRemoteFlag(long user, String id, Flags.Flag flag, boolean enabled) {
    long messageId = parseId(id);
    var rows = jdbc.query("SELECT m.account_id,m.remote_uid,m.remote_folder,m.uid_validity,a.* FROM studyflow_mail_messages m JOIN studyflow_mail_accounts a ON a.id=m.account_id WHERE m.user_id=? AND m.id=?",
        (r, n) -> new Object[] { r.getLong("account_id"), r.getObject("remote_uid"), r.getString("remote_folder"),
            r.getObject("uid_validity"), ACCOUNT.mapRow(r, n) }, user, messageId);
    if (rows.isEmpty()) throw ApiException.missing();
    Object[] row = rows.get(0);
    if (row[1] != null && row[2] != null && row[3] != null) {
      MailViews.Account account = (MailViews.Account) row[4];
      try {
        validateServer(account.imapHost(), account.imapPort());
        long accountId = parseId(account.id());
        String credential = credential(user, accountId);
        Store store = imapStore(account, credential);
        try {
          Folder folder = store.getFolder(String.valueOf(row[2]));
          folder.open(Folder.READ_WRITE);
          try {
            UIDFolder uids = (UIDFolder) folder;
            if (uids.getUIDValidity() != ((Number) row[3]).longValue()) throw new ApiException(409, "MAIL_REMOTE_STATE_CHANGED", "远程邮箱文件夹已变化，请先刷新邮件");
            Message remote = uids.getMessageByUID(((Number) row[1]).longValue());
            if (remote == null) throw new ApiException(409, "MAIL_REMOTE_MESSAGE_MISSING", "远程邮件已不存在，请刷新邮件列表");
            remote.setFlag(flag, enabled);
          } finally {
            if (folder.isOpen()) folder.close(false);
          }
        } finally {
          if (store.isConnected()) store.close();
        }
      } catch (ApiException e) {
        throw e;
      } catch (Exception e) {
        throw mailFailure(e, "无法更新远程邮箱状态");
      }
    }
    String column = flag == Flags.Flag.SEEN ? "is_read" : "is_starred";
    jdbc.update("UPDATE studyflow_mail_messages SET " + column + "=?,updated_at=CURRENT_TIMESTAMP(3) WHERE user_id=? AND id=?", enabled, user, messageId);
  }

  private void saveRemote(long id,long user,long accountId,long uid,long validity,String folder,String folderType,Parsed p) throws Exception { boolean sent="SENT".equals(folderType);jdbc.update("INSERT INTO studyflow_mail_messages(id,user_id,account_id,message_id,remote_uid,uid_validity,remote_folder,folder_type,subject,sender_name,sender_email,recipients,cc_recipients,content_text,content_html,preview,is_read,is_starred,has_attachment,status,sent_at,received_at) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",id,user,accountId,p.messageId,uid,validity,folder,folderType,p.subject,p.fromName,p.fromEmail,json.writeValueAsString(p.to),json.writeValueAsString(p.cc),p.text,p.html,preview(p.text),p.read,p.flagged,!p.attachments.isEmpty(),sent?"SENT":"RECEIVED",sent&&p.date!=null?new java.sql.Timestamp(p.date.getTime()):null,!sent&&p.date!=null?new java.sql.Timestamp(p.date.getTime()):null); for(PartAttachment attachment:p.attachments){Files.createDirectories(storage.resolve(String.valueOf(user)));Path path=storage.resolve(String.valueOf(user)).resolve(UUID.randomUUID().toString());Files.write(path,attachment.content);jdbc.update("INSERT INTO studyflow_mail_attachments(id,user_id,message_id,file_name,content_type,file_size,storage_key,remote_part_id) VALUES(?,?,?,?,?,?,?,?)",numericId(),user,id,safeName(attachment.name),attachment.type,attachment.content.length,path.toString(),attachment.name);} }
  private record Parsed(String messageId,String subject,String fromName,String fromEmail,List<String> to,List<String> cc,String text,String html,Date date,boolean read,boolean flagged,List<PartAttachment> attachments) {}
  private record PartAttachment(String name,String type,byte[] content) {}
  private Parsed parse(Message m) throws Exception { List<String> to=addresses(m.getRecipients(Message.RecipientType.TO)),cc=addresses(m.getRecipients(Message.RecipientType.CC)); Address from=m.getFrom()==null||m.getFrom().length==0?null:m.getFrom()[0]; InternetAddress ia=from instanceof InternetAddress?(InternetAddress)from:null; List<PartAttachment> attachments=new ArrayList<>(); String[] bodies=body(m,attachments); return new Parsed(firstHeader(m,"Message-ID"),m.getSubject()==null?"":m.getSubject(),ia==null?"":ia.getPersonal(),ia==null?String.valueOf(from):ia.getAddress(),to,cc,bodies[0],bodies[1],m.getSentDate(),m.isSet(Flags.Flag.SEEN),m.isSet(Flags.Flag.FLAGGED),attachments); }
  private String[] body(Part part,List<PartAttachment> attachments) throws Exception { String text="",html=""; String filename=part.getFileName(); if(filename!=null && (!Part.INLINE.equalsIgnoreCase(part.getDisposition()) || !part.isMimeType("text/*"))){if(attachments.size()>=MAX_ATTACHMENTS_PER_MESSAGE)throw new IllegalArgumentException("too many attachments");Object content=part.getContent();byte[] bytes;if(content instanceof InputStream stream){bytes=stream.readNBytes(MAX_ATTACHMENT_BYTES+1);}else if(content instanceof byte[] value){bytes=value;}else{return new String[]{"",""};}if(bytes.length>MAX_ATTACHMENT_BYTES)throw new IllegalArgumentException("attachment exceeds limit");attachments.add(new PartAttachment(filename,part.getContentType(),bytes));return new String[]{"",""}; } if(part.isMimeType("text/plain")) text=String.valueOf(part.getContent()); else if(part.isMimeType("text/html")) html=String.valueOf(part.getContent()); else if(part.isMimeType("multipart/*")){Multipart multi=(Multipart)part.getContent();for(int i=0;i<multi.getCount();i++){String[] b=body(multi.getBodyPart(i),attachments);if(!b[0].isBlank())text=b[0];if(!b[1].isBlank())html=b[1];}} return new String[]{text,html}; }
  private List<String> addresses(Address[] a){if(a==null)return List.of();List<String> out=new ArrayList<>();for(Address x:a)out.add(x.toString());return out;}
  private MailViews.Message message(java.sql.ResultSet r,int n)throws java.sql.SQLException { return new MailViews.Message(String.valueOf(r.getLong("id")),String.valueOf(r.getLong("account_id")),r.getString("folder_type").equals("SENT")?"sent":"inbox",r.getString("sender_name"),r.getString("sender_email"),readList(r.getString("recipients")),readList(r.getString("cc_recipients")),r.getString("subject"),r.getString("content_text"),r.getString("content_html"),r.getString("preview"),timestamp(r.getTimestamp("received_at")),timestamp(r.getTimestamp("sent_at")),!r.getBoolean("is_read"),r.getBoolean("is_starred"),r.getBoolean("has_attachment"),attachments(r.getLong("id")),r.getString("folder_type").equals("SENT")?r.getString("status").toLowerCase(Locale.ROOT):null,null); }
  private List<MailViews.Attachment> attachments(long message){return jdbc.query("SELECT id,file_name,content_type,file_size FROM studyflow_mail_attachments WHERE message_id=?",(r,n)->new MailViews.Attachment(String.valueOf(r.getLong(1)),r.getString(2),r.getString(3),r.getLong(4)),message);}
  private record FileAttachment(String fileName,String contentType,Path path){}
  private FileAttachment unattachedAttachment(long user,String id){try{var r=jdbc.queryForMap("SELECT file_name,content_type,storage_key FROM studyflow_mail_attachments WHERE user_id=? AND id=? AND message_id IS NULL",user,parseId(id));Path p=Path.of(String.valueOf(r.get("storage_key"))).toAbsolutePath().normalize();if(!p.startsWith(storage)||!Files.isRegularFile(p))throw ApiException.missing();return new FileAttachment(String.valueOf(r.get("file_name")),String.valueOf(r.get("content_type")),p);}catch(ApiException e){throw e;}catch(Exception e){throw ApiException.missing();}}
  private FileAttachment attachment(String id,long user){try{var r=jdbc.queryForMap("SELECT file_name,content_type,storage_key FROM studyflow_mail_attachments WHERE user_id=? AND id=?",user,parseId(id));Path p=Path.of(String.valueOf(r.get("storage_key"))).toAbsolutePath().normalize();if(!p.startsWith(storage)||!Files.isRegularFile(p))throw ApiException.missing();return new FileAttachment(String.valueOf(r.get("file_name")),String.valueOf(r.get("content_type")),p);}catch(ApiException e){throw e;}catch(Exception e){throw ApiException.missing();}}
  private JavaMailSenderImpl smtp(MailViews.Account a,String credential){JavaMailSenderImpl s=new JavaMailSenderImpl();s.setHost(a.smtpHost());s.setPort(a.smtpPort());s.setUsername(a.username());s.setPassword(credential);s.setProtocol("smtp");Properties p=s.getJavaMailProperties();p.put("mail.smtp.auth","true");if("ssl".equalsIgnoreCase(a.smtpEncryption())){p.put("mail.smtp.ssl.enable","true");p.put("mail.smtp.ssl.checkserveridentity","true");p.put("mail.smtp.starttls.enable","false");}else{p.put("mail.smtp.starttls.enable","true");p.put("mail.smtp.starttls.required","true");p.put("mail.smtp.ssl.checkserveridentity","true");}p.put("mail.smtp.connectiontimeout","10000");p.put("mail.smtp.timeout","10000");p.put("mail.smtp.writetimeout","10000");return s;}
  private Store imapStore(MailViews.Account a,String credential)throws Exception{validateServer(a.imapHost(),a.imapPort());Properties p=new Properties();String protocol="ssl".equalsIgnoreCase(a.imapEncryption())?"imaps":"imap";p.put("mail."+protocol+".ssl.checkserveridentity","true");if(protocol.equals("imap")){p.put("mail.imap.starttls.enable","true");p.put("mail.imap.starttls.required","true");}p.put("mail."+protocol+".connectiontimeout","10000");p.put("mail."+protocol+".timeout","10000");Session s=Session.getInstance(p);Store store=s.getStore(protocol);store.connect(a.imapHost(),a.imapPort(),a.username(),credential);identifyImapClient(store);return store;}
  private MailViews.ConnectionResult testImap(MailDtos.AccountInput i,String c){long t=System.currentTimeMillis();Store store=null;Folder folder=null;try{Properties p=new Properties();String protocol="ssl".equalsIgnoreCase(i.imapEncryption())?"imaps":"imap";p.put("mail."+protocol+".ssl.checkserveridentity","true");p.put("mail."+protocol+".connectiontimeout","10000");p.put("mail."+protocol+".timeout","10000");if(protocol.equals("imap")){p.put("mail.imap.starttls.enable","true");p.put("mail.imap.starttls.required","true");}store=Session.getInstance(p).getStore(protocol);store.connect(i.imapHost(),i.imapPort(),loginUsername(i),c);identifyImapClient(store);folder=store.getFolder("INBOX");folder.open(Folder.READ_ONLY);return new MailViews.ConnectionResult(true,"IMAP 连接成功",System.currentTimeMillis()-t);}catch(Exception e){return new MailViews.ConnectionResult(false,errorKind(e,"IMAP 连接失败"),System.currentTimeMillis()-t);}finally{try{if(folder!=null&&folder.isOpen())folder.close(false);}catch(Exception ignored){}try{if(store!=null&&store.isConnected())store.close();}catch(Exception ignored){}}}
  private void identifyImapClient(Store store) {
    if (store instanceof IMAPStore imap) {
      try {
        imap.id(Map.of("name", "StudyFlow", "version", "1.0.0", "vendor", "StudyFlow"));
      } catch (jakarta.mail.MessagingException ignored) {
        // Some IMAP servers do not implement the optional ID command.
      }
    }
  }
  private MailViews.ConnectionResult testSmtp(MailDtos.AccountInput i,String c){long t=System.currentTimeMillis();try{JavaMailSenderImpl s=new JavaMailSenderImpl();s.setHost(i.smtpHost());s.setPort(i.smtpPort());s.setUsername(loginUsername(i));s.setPassword(c);Properties p=s.getJavaMailProperties();p.put("mail.smtp.auth","true");if("ssl".equalsIgnoreCase(i.smtpEncryption())){p.put("mail.smtp.ssl.enable","true");p.put("mail.smtp.ssl.checkserveridentity","true");}else{p.put("mail.smtp.starttls.enable","true");p.put("mail.smtp.starttls.required","true");p.put("mail.smtp.ssl.checkserveridentity","true");}p.put("mail.smtp.connectiontimeout","10000");p.put("mail.smtp.timeout","10000");p.put("mail.smtp.writetimeout","10000");s.testConnection();return new MailViews.ConnectionResult(true,"SMTP 连接成功",System.currentTimeMillis()-t);}catch(Exception e){return new MailViews.ConnectionResult(false,errorKind(e,"SMTP 连接失败"),System.currentTimeMillis()-t);}}
  private String firstHeader(Message message,String name)throws Exception { String[] values=message.getHeader(name); return values==null||values.length==0?null:values[0]; }
  private long parseId(String value) { try{return Long.parseLong(value);}catch(Exception e){throw ApiException.invalid("邮件记录编号无效");} }
  private String credentialEncrypted(long user,long id){return jdbc.query("SELECT credential_encrypted FROM studyflow_mail_accounts WHERE user_id=? AND id=?",(r,n)->r.getString(1),user,id).stream().findFirst().orElseThrow(ApiException::missing);}
  private String credential(long user, long accountId) {
    String encrypted = credentialEncrypted(user, accountId);
    String binding = binding(user, accountId);
    try {
      return cipher.decrypt(encrypted, binding);
    } catch (ApiException currentKeyFailure) {
      try {
        String legacy;
        try {
          legacy = modelCipher.decrypt(encrypted, binding);
        } catch (ApiException ignored) {
          legacy = previousMailCipher.decrypt(encrypted, binding);
        }
        String migrated = cipher.encrypt(legacy, binding);
        jdbc.update("UPDATE studyflow_mail_accounts SET credential_encrypted=?,updated_at=CURRENT_TIMESTAMP(3) WHERE user_id=? AND id=?", migrated, user, accountId);
        return legacy;
      } catch (ApiException legacyKeyFailure) {
        throw currentKeyFailure;
      }
    }
  }
  private String loginUsername(MailDtos.AccountInput i){return i.username()==null||i.username().isBlank()?i.emailAddress():i.username();}
  private String requiredCredential(String c){if(c==null||c.isBlank())throw ApiException.invalid("请填写邮箱授权码或认证凭证");return c;}
  private String binding(long user,long id){return user+":"+id;}
  private long id(){return numericId();} private long numericId(){for(int i=0;i<8;i++){long v=ids.nextId();if(jdbc.queryForObject("SELECT COUNT(*) FROM studyflow_mail_accounts WHERE id=?",Integer.class,v)==0&&jdbc.queryForObject("SELECT COUNT(*) FROM studyflow_mail_messages WHERE id=?",Integer.class,v)==0&&jdbc.queryForObject("SELECT COUNT(*) FROM studyflow_mail_attachments WHERE id=?",Integer.class,v)==0)return v;}throw new ApiException(503,"ID_GENERATION_FAILED","暂时无法生成记录编号");}
  private void validateEncryption(String value) { if (value == null || !List.of("ssl", "starttls").contains(value.toLowerCase(Locale.ROOT))) throw ApiException.invalid("邮箱加密方式必须为 SSL/TLS 或 STARTTLS"); }
  private static String limit(String s,int n){if(s==null)return "";return s.length()>n?s.substring(0,n):s;} private static String preview(String s){return limit((s==null?"":s).replaceAll("\\s+"," ").trim(),500);} private static String safeName(String s){String n=s==null?"attachment":s.replace('\\','_').replace('/','_').trim();return n.isBlank()?"attachment":limit(n,255);} private static Instant timestamp(java.sql.Timestamp t){return t==null?null:t.toInstant();}
  private List<String> readList(String s){try{return s==null?List.of():json.readValue(s,STRINGS);}catch(Exception e){Events.warn("mail","recipient_list_fallback",e);return List.of();}}
  private void validateServer(String host,int port){serverAddressPolicy.validate(host,port);}
  private String errorKind(Exception e,String fallback){
    if("IMAP 连接失败".equals(fallback)||"SMTP 连接失败".equals(fallback))
      Events.warn("mail","connection_failed",e,"protocol",fallback.substring(0,4));
    for(Throwable cause=e;cause!=null;cause=cause.getCause()){
      String message=String.valueOf(cause.getMessage()).toLowerCase(Locale.ROOT);
      if(message.contains("auth")||message.contains("login failed")||message.contains("invalid credentials"))return "AUTH_FAILED：邮箱服务器拒绝认证，请检查授权码及对应收发服务状态";
      if(message.contains("timeout"))return "CONNECTION_TIMEOUT：连接邮箱服务器超时，请检查网络及对应服务状态";
      if(message.contains("unknownhost")||message.contains("name or service not known"))return "DNS_ERROR：邮箱服务器域名解析失败";
      if(message.contains("ssl")||message.contains("tls")||message.contains("handshake")||message.contains("certificate"))return "TLS_ERROR：邮箱服务器 SSL/TLS 握手失败，请检查端口与加密方式";
      if(message.contains("connection refused")||message.contains("no route to host")||message.contains("network is unreachable"))return "NETWORK_ERROR：无法连接邮箱服务器端口，请检查服务是否开启及网络策略";
    }
    return fallback;
  }
  private ApiException mailFailure(Exception e,String fallback){String m=errorKind(e,fallback);String code=m.startsWith("AUTH_FAILED")?"MAIL_AUTH_FAILED":m.startsWith("CONNECTION_TIMEOUT")?"MAIL_CONNECTION_TIMEOUT":"MAIL_CONNECTION_FAILED";return new ApiException(502,code,m,e);}
  private String safeMailMessage(Exception e){return limit(errorKind(e,"邮件服务暂时不可用"),500);}
}






