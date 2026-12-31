package com.studyflow.notification;

import org.apache.ibatis.annotations.*;
import java.util.List;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.studyflow.notification.entity.Message;

@Mapper
public interface NotificationMapper extends BaseMapper<Message> {
  @Select("SELECT id FROM studyflow_notifications WHERE user_id=#{user} AND event_key=#{key} FOR UPDATE")
  String eventIdForUpdate(long user,String key);
  @Select("SELECT id,content AS title,created_at FROM studyflow_notifications WHERE user_id=#{user} AND visible=TRUE AND deleted_at IS NULL AND notification_type='knowledge' ORDER BY created_at DESC,id DESC LIMIT 50")
  List<NotificationService.Event> events(long user);
  @Select("SELECT COUNT(*) total,COUNT(read_at) seen FROM studyflow_notifications WHERE user_id=#{user} AND visible=TRUE AND deleted_at IS NULL")
  Counts counts(long user);
  record Counts(long total,long seen) {}
  @Select("SELECT COUNT(*) FROM knowledge_base WHERE user_id=#{user} AND id=#{id}") int knowledge(long user,String id);
  @Select("SELECT COUNT(*) FROM chat_conversations WHERE user_id=#{user} AND id=#{id}") int chat(long user,String id);
  @Select("SELECT COUNT(*) FROM studyflow_scheduled_tasks WHERE user_id=#{user} AND id=#{id}") int task(long user,String id);
  @Select("SELECT COUNT(*) FROM studyflow_bots WHERE user_id=#{user} AND id=#{id} AND deleted_at IS NULL") int bot(long user,String id);
  @Select("SELECT COUNT(*) FROM studyflow_mail_messages WHERE user_id=#{user} AND id=#{id}") int mail(long user,String id);
  @Select("SELECT COUNT(*) FROM studyflow_mail_accounts WHERE user_id=#{user} AND id=#{id}") int account(long user,String id);
  @Select("SELECT COUNT(*) FROM ai_providers WHERE user_id=#{user} AND id=#{id}") int provider(long user,String id);
}
