package com.studyflow.knowledge.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.studyflow.knowledge.entity.KnowledgeDocument;
import org.apache.ibatis.annotations.*;
import java.time.Instant;
import java.util.List;

@Mapper
public interface DocumentMapper extends BaseMapper<KnowledgeDocument> {
  @Select("SELECT * FROM knowledge_document WHERE user_id=#{user} AND id=#{id} FOR UPDATE")
  KnowledgeDocument lock(long user,String id);
  @Select("SELECT * FROM knowledge_document WHERE status='QUEUED' OR lease_until<#{now} ORDER BY updated_at LIMIT 2")
  List<KnowledgeDocument> due(Instant now);
  @Update("""
      UPDATE knowledge_document SET learning_points=CASE WHEN extracted_text=#{text} THEN learning_points END,
        points_status=CASE WHEN extracted_text=#{text} AND points_status='READY' THEN points_status END,
        points_attempt=CASE WHEN extracted_text=#{text} AND learning_points IS NOT NULL THEN points_attempt ELSE 0 END,
        extracted_text=#{text} WHERE id=#{id} AND user_id=#{user} AND index_version=#{version}
      """)
  int cache(long user,String id,String version,String text);
  @Select("SELECT COUNT(*) FROM knowledge_document WHERE user_id=#{user} AND batch_id=#{batch} AND (status='QUEUED' OR lease_until IS NOT NULL)")
  int pending(long user,String batch);
  @Select("SELECT id FROM knowledge_document WHERE user_id=#{user} AND knowledge_base_id=#{base} AND id>#{after} ORDER BY id LIMIT 100")
  List<String> ids(long user,String base,String after);
  @Select("SELECT DISTINCT collection_name FROM knowledge_document WHERE user_id=#{user} AND knowledge_base_id=#{base} AND status='READY' AND model_key=#{key}")
  List<String> collections(long user,String base,String key);
  record Cleanup(String indexVersion,String collectionName,long userId,String knowledgeBaseId,String documentId) {}
  @Insert("INSERT INTO knowledge_vector_cleanup(index_version,collection_name,user_id,knowledge_base_id,document_id,retry_at) VALUES(#{d.indexVersion},#{d.collectionName},#{d.userId},#{d.knowledgeBaseId},#{d.id},#{at})")
  void retire(KnowledgeDocument d,Instant at);
  @Select("SELECT index_version,collection_name,user_id,knowledge_base_id,document_id FROM knowledge_vector_cleanup WHERE retry_at<=#{now} ORDER BY retry_at LIMIT 10")
  List<Cleanup> cleanups(Instant now);
  @Update("UPDATE knowledge_vector_cleanup SET retry_at=#{next} WHERE index_version=#{version}")
  void defer(String version,Instant next);
  @Delete("DELETE FROM knowledge_vector_cleanup WHERE index_version=#{version}")
  void done(String version);
}
