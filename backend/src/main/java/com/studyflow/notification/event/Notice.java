package com.studyflow.notification.event;

import java.time.Instant;
import java.util.Set;

/** Module and safe external title are fixed by the event kind, never supplied by an HTTP caller. */
public record Notice(long userId, NoticeKind kind, String businessId, String eventId, Instant occurredAt,
                     String label, Set<String> channels) {
  public Notice(long user,NoticeKind kind,String businessId,String key) {
    this(user,kind,businessId,key,Instant.now(),"",Set.of("in_app","email","qqbot"));
  }
  public static Notice qq(long user,NoticeKind kind,String businessId,String key) {
    return new Notice(user,kind,businessId,key,Instant.now(),"",Set.of("qqbot"));
  }
  public String sourceModule() { return kind.module; }
  public String content() {
    String text=label==null?"":label.strip().replaceAll("[\\p{Cntrl}]"," ");
    if(text.matches("(?is).*(bearer|password|secret|token|api[ _-]?key|jdbc:|授权码|密码|密钥|[a-z0-9_-]{24,}).*")) text="";
    if(text.codePointCount(0,text.length())>160) text=text.substring(0,text.offsetByCodePoints(0,160));
    return kind.title+(text.isBlank()?"":"："+text)+(kind.security()?"。如非本人操作，请立即检查账号安全。":"。请在学流中查看详情。");
  }
  public record Change(long userId,String action,String id,boolean browser,boolean sound,String title,String conversation) {
    public Change(long user,String action) { this(user,action,"",false,false,"",""); }
  }
}
