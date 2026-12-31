package com.studyflow.agent;

import com.studyflow.chat.stream.GenerationTask;
import com.studyflow.common.ApiException;
import com.studyflow.mail.*;
import jakarta.validation.constraints.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.regex.Pattern;

@Service
record AgentMailPolicy(JdbcTemplate db, MailService mail) {
  record Input(@NotBlank String accountId,@NotBlank @Email @Size(max=254) String recipient,
               @Min(1) @Max(1440) int intervalMinutes,@Min(1) @Max(168) int hours) {}
  record Grant(String accountId,String sender,String recipient,int intervalMinutes,Instant expiresAt) {}
  record Account(String id,String address) {}
  record View(List<Account> accounts,Grant grant) {}

  private Grant current(long user){
    return db.query("SELECT * FROM agent_mail_grant WHERE user_id=? AND expires_at>?",
        (r,i)->new Grant(r.getString("account_id"),r.getString("sender"),r.getString("recipient"),r.getInt("interval_minutes"),r.getTimestamp("expires_at").toInstant()),user,Timestamp.from(Instant.now()))
        .stream().findFirst().orElse(null);
  }
  View view(long user){return new View(mail.accounts(user).stream().map(a->new Account(a.id(),a.emailAddress())).toList(),current(user));}
  View save(long user,Input input){
    var from=mail.accounts(user).stream().filter(a->a.id().equals(input.accountId())).findFirst().orElseThrow(()->ApiException.invalid("请选择本人的发件账户"));
    var expiry=Timestamp.from(Instant.now().plusSeconds(3600L*input.hours()));
    db.update("""
        INSERT INTO agent_mail_grant(user_id,account_id,sender,recipient,interval_minutes,expires_at) VALUES(?,?,?,?,?,?)
        ON DUPLICATE KEY UPDATE account_id=?,sender=?,recipient=?,interval_minutes=?,expires_at=?
        """,user,from.id(),from.emailAddress(),input.recipient(),input.intervalMinutes(),expiry,
        from.id(),from.emailAddress(),input.recipient(),input.intervalMinutes(),expiry);
    return view(user);
  }
  View revoke(long user){db.update("DELETE FROM agent_mail_grant WHERE user_id=?",user);return view(user);}

  // Generated content cannot bypass review, even with a grant.
  boolean reserve(GenerationTask t,MailViews.Account from,MailDtos.SendInput input){
    if(input.to().size()!=1||!input.cc().isEmpty()||!input.attachmentIds().isEmpty())return false;
    String recipient=input.to().get(0);
    if(!t.learningQuestion.strip().matches("(?s)(?:请)?发送邮件给\\s*"+Pattern.quote(recipient)+"[，,\\s]+主题[：:]\\s*"+
        Pattern.quote(input.subject())+"[，,\\s]+正文[：:]\\s*"+Pattern.quote(input.textBody())))return false;
    var grant=current(t.userId);
    if(grant==null||!grant.accountId().equals(from.id())||!grant.sender().equals(from.emailAddress())||!grant.recipient().equals(recipient))return false;
    var now=Instant.now();
    return db.update("""
        UPDATE agent_mail_grant SET next_at=? WHERE user_id=? AND account_id=? AND sender=? AND recipient=? AND interval_minutes=?
        AND expires_at=? AND expires_at>? AND (next_at IS NULL OR next_at<=?)
        """,Timestamp.from(now.plusSeconds(60L*grant.intervalMinutes())),t.userId,from.id(),from.emailAddress(),recipient,
        grant.intervalMinutes(),Timestamp.from(grant.expiresAt()),Timestamp.from(now),Timestamp.from(now))==1;
  }
  void claim(GenerationTask t,MailViews.Account from,MailDtos.SendInput input,boolean automatic){
    if(automatic){
      var g=current(t.userId);
      if(g==null||!g.accountId().equals(from.id())||!g.sender().equals(from.emailAddress())||!g.recipient().equals(input.to().get(0)))
        throw ApiException.invalid("自动发送授权已撤销或失效");
    }
    // Commit before SMTP, including when the outcome of submission will be unknown.
    try{db.update("INSERT INTO agent_mail_dispatch(user_id,source_id,task_id) VALUES(?,?,?)",t.userId,t.userMessageId,t.id);}
    catch(DuplicateKeyException e){throw ApiException.invalid("本条消息已提交过邮件，请核实发件箱，不会重复发送");}
  }
}
