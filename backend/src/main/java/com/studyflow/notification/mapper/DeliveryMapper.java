package com.studyflow.notification.mapper;

import org.apache.ibatis.annotations.*;
import com.studyflow.notification.vo.NotificationViews.TaskOrigin;
import java.time.Instant;
import java.util.List;

@Mapper
public interface DeliveryMapper {
  @Insert("""
      INSERT INTO studyflow_notification_delivery(message_id,channel,state,due_at,destination_version)
      VALUES(#{id},#{channel},'PENDING',#{due},#{version})
      ON DUPLICATE KEY UPDATE message_id=message_id
      """)
  void enqueue(String id,String channel,Instant due,String version);
  record Job(String id,int attempts,String version,String channel) {}
  @Select("SELECT message_id AS id,attempts,destination_version AS version,channel FROM studyflow_notification_delivery WHERE channel IN ('EMAIL','QQ') AND state IN ('PENDING','RETRY_WAITING') AND due_at<=#{now} ORDER BY due_at LIMIT 12")
  List<Job> due(Instant now);
  @Update("UPDATE studyflow_notification_delivery SET state='SENDING',due_at=#{lease} WHERE message_id=#{id} AND channel=#{channel} AND state IN ('PENDING','RETRY_WAITING') AND due_at<=#{now}")
  int claim(String id,String channel,Instant now,Instant lease);
  @Update("UPDATE studyflow_notification_delivery SET state=#{state},attempts=#{attempts},error_code=#{reason},due_at=#{due},sent_at=#{sent} WHERE message_id=#{id} AND channel=#{channel} AND state='SENDING'")
  void finish(String id,String channel,String state,int attempts,String reason,Instant due,Instant sent);
  @Update("UPDATE studyflow_notification_delivery SET state='UNKNOWN',error_code='INTERRUPTED' WHERE state='SENDING' AND due_at<#{now}")
  void expire(Instant now);
  @Select("SELECT state FROM studyflow_notification_delivery d JOIN studyflow_notifications n ON n.id=d.message_id WHERE n.user_id=#{user} AND n.id=#{id} AND n.event_type='EMAIL_TEST'")
  String testState(long user,String id);
  @Select("SELECT d.state FROM studyflow_notification_delivery d JOIN studyflow_notifications n ON n.id=d.message_id WHERE d.channel='EMAIL' AND n.user_id=#{user} AND n.id=#{id} AND n.visible=TRUE AND n.deleted_at IS NULL")
  String emailState(long user,String id);
  @Select("""
      SELECT l.execution_id,l.task_name_snapshot AS task_name,l.trigger_type,l.scheduled_at,l.started_at,
             l.finished_at,l.notification_result,d.sent_at AS email_sent_at,q.state AS qq_state,q.sent_at AS qq_sent_at
      FROM studyflow_task_execution_logs l
      LEFT JOIN studyflow_notification_delivery d ON d.message_id=l.notification_id AND d.channel='EMAIL'
      LEFT JOIN studyflow_notification_delivery q ON q.message_id=l.notification_id AND q.channel='QQ'
      WHERE l.user_id=#{user} AND l.task_id=#{task} AND l.notification_id=#{id} LIMIT 1
      """)
  TaskOrigin taskOrigin(long user,String task,String id);
}
