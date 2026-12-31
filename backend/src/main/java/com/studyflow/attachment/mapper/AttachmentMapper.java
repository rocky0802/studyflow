package com.studyflow.attachment.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.studyflow.attachment.entity.Attachment;
import org.apache.ibatis.annotations.*;
import java.util.List;
import java.time.Instant;

@Mapper
public interface AttachmentMapper extends BaseMapper<Attachment> {
  @Select("SELECT id FROM chat_messages WHERE conversation_id=#{conversation} AND image_task_id=#{task} AND role='assistant'")
  String answer(String conversation,String task);
  @Select("SELECT * FROM studyflow_attachments WHERE user_id=#{user} AND id=#{id} FOR UPDATE")
  Attachment lock(long user,String id);
  @Select("SELECT a.* FROM studyflow_attachments a JOIN studyflow_message_attachments l ON a.id=l.attachment_id WHERE l.message_id=#{message} AND a.user_id=#{user} ORDER BY l.ordinal_no")
  List<Attachment> linked(long user,String message);
  @Insert("INSERT INTO studyflow_message_attachments(message_id,attachment_id,ordinal_no) VALUES(#{message},#{id},#{position})")
  void bind(String message,String id,int position);
  @Insert("INSERT INTO studyflow_attachment_contents(attachment_id,chunk_no,body) VALUES(#{id},#{position},#{body})")
  void chunk(String id,int position,String body);
  @Select("SELECT body FROM studyflow_attachment_contents WHERE attachment_id=#{id} ORDER BY chunk_no")
  List<String> chunks(String id);
  @Select("SELECT (SELECT COUNT(*) FROM studyflow_message_attachments WHERE attachment_id=#{id}) + (SELECT COUNT(*) FROM knowledge_document WHERE attachment_id=#{id})")
  int referencesTo(String id);
  @Select("SELECT * FROM studyflow_attachments a WHERE updated_at < #{cutoff} AND NOT EXISTS (SELECT 1 FROM studyflow_message_attachments l WHERE l.attachment_id=a.id) AND NOT EXISTS (SELECT 1 FROM knowledge_document d WHERE d.attachment_id=a.id) ORDER BY updated_at LIMIT 100")
  List<Attachment> expired(Instant cutoff);
  @Update("UPDATE studyflow_attachments SET parse_status=#{status},notice=#{notice},updated_at=CURRENT_TIMESTAMP WHERE id=#{id} AND user_id=#{user}")
  void status(long user,String id,String status,String notice);
}
