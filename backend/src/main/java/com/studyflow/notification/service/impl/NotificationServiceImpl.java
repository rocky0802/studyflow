package com.studyflow.notification.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.studyflow.common.ApiException;
import com.studyflow.notification.*;
import com.studyflow.notification.dto.NotificationRequests.Filter;
import com.studyflow.notification.entity.Message;
import com.studyflow.notification.mapper.DeliveryMapper;
import com.studyflow.notification.event.Notice;
import com.studyflow.notification.vo.NotificationViews.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.*;

@Service
public class NotificationServiceImpl implements NotificationService {
  private final NotificationMapper mapper;
  private final ApplicationEventPublisher publisher;
  private final DeliveryMapper deliveries;
  public NotificationServiceImpl(NotificationMapper mapper,ApplicationEventPublisher publisher,DeliveryMapper deliveries) {
    this.mapper=mapper;this.publisher=publisher;this.deliveries=deliveries;
  }
  public List<Event> events(long user) { return mapper.events(user); }
  public Summary summary(long user) {
    var c=mapper.counts(user);return new Summary(c.total(),c.total()-c.seen(),c.seen());
  }
  private com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<Message> inbox(long user) {
    return Wrappers.<Message>query().eq("user_id",user).eq("visible",true).isNull("deleted_at");
  }
  @Transactional(readOnly=true)
  public Page list(long user,Filter f) {
    var query=inbox(user);
    if(f.read()!=null) { if(f.read()) query.isNotNull("read_at");else query.isNull("read_at"); }
    if(f.type()!=null&&!f.type().isBlank()) query.eq("notification_type",f.type());
    if(f.level()!=null&&!f.level().isBlank()) query.eq("severity",f.level());
    if(f.keyword()!=null&&!f.keyword().isBlank()) {
      String key=f.keyword().strip().toLowerCase(Locale.ROOT);
      query.apply("(LOCATE({0},LOWER(title))>0 OR LOCATE({0},LOWER(content))>0)",key);
    }
    long total=mapper.selectCount(query);
    query.orderByDesc("created_at","id").last("LIMIT "+f.pageSize()+" OFFSET "+((f.page()-1)*f.pageSize()));
    return new Page(mapper.selectList(query).stream().map(m->view(m,false)).toList(),total);
  }
  public Item detail(long user,String id) {
    var row=mapper.selectOne(inbox(user).eq("id",id));
    if(row==null) throw ApiException.missing();
    return view(row,true);
  }
  private Item view(Message m,boolean check) {
    String id=m.relatedId;long user=m.userId;
    boolean learning=m.eventType!=null&&m.eventType.startsWith("STUDY_");
    String url=switch(m.notificationType) {
      case "knowledge","ocr" -> id==null?"/knowledge":check&&mapper.knowledge(user,id)==0?null:"/knowledge/"+id;
      case "chat","recording" -> m.eventType!=null && m.eventType.startsWith("RECORDING_") ? "/recording/"+id :
          id==null?"/chat":check&&mapper.chat(user,id)==0?null:"/chat?conversation="+id;
      case "scheduled_task","study" -> learning ? (id==null?"/learning":"/learning?"+("STUDY_DRAFT".equals(m.eventType)?"draft=":"task=")+id)
          : m.eventType==null?"/scheduler":check&&mapper.task(user,id)==0?null:"/scheduler?task="+id;
      case "model" -> check&&mapper.provider(user,id)==0?null:"/providers";
      case "bot" -> check&&mapper.bot(user,id)==0?null:"/bot";
      case "mail" -> check&&("MAIL_NEW".equals(m.eventType)?mapper.mail(user,id):mapper.account(user,id))==0?null:"/mail";
      default -> "/profile";
    };
    String summary=m.content.codePointCount(0,m.content.length())>100?m.content.substring(0,m.content.offsetByCodePoints(0,100))+"…":m.content;
    return new Item(m.id,m.notificationType,m.severity,m.title,check?m.content:summary,summary,m.readAt!=null,m.createdAt,m.readAt,id,m.eventType,url,url==null,
        check?deliveries.emailState(user,m.id):null,
        check&&!learning&&id!=null&&("scheduled_task".equals(m.notificationType)||"study".equals(m.notificationType))
            ?deliveries.taskOrigin(user,id,m.id):null);
  }
  @Transactional
  public void change(long user,Operation op,List<String> ids) {
    var update=Wrappers.<Message>update().eq("user_id",user).eq("visible",true).isNull("deleted_at");
    if(op==Operation.READ || op==Operation.UNREAD || op==Operation.DELETE) {
      var unique=new HashSet<>(ids);
      if(unique.isEmpty() || mapper.selectList(inbox(user).select("id").in("id",unique).last("FOR UPDATE")).size()!=unique.size()) throw ApiException.missing();
      update.in("id",unique);
    }
    boolean delete=switch(op) {
      case READ,READ_ALL -> { update.isNull("read_at").set("read_at",Instant.now());yield false; }
      case UNREAD -> { update.set("read_at",null);yield false; }
      default -> { if(op==Operation.DELETE_READ) update.isNotNull("read_at");update.set("deleted_at",Instant.now());yield true; }
    };
    if(mapper.update(null,update)>0) publisher.publishEvent(new Notice.Change(user,delete?"deleted":"updated"));
  }
}
