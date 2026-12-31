package com.studyflow.knowledge.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.studyflow.knowledge.entity.KnowledgeBase;
import com.studyflow.knowledge.vo.KnowledgeViews.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface KnowledgeMapper extends BaseMapper<KnowledgeBase> {
  @Select("SELECT id FROM studyflow_users WHERE id=#{user} FOR UPDATE")
  Long lockOwner(long user);
  @Insert("""
    INSERT INTO knowledge_retrieval_log(user_id,knowledge_base_id,strategy,embedding_model_id,rerank_model_id,hit_count,latency_ms,created_at)
    VALUES(#{user},#{base},#{strategy},#{embedding},#{rerank},#{hits},#{ms},CURRENT_TIMESTAMP(3))
    """)
  void logRetrieval(long user,String base,String strategy,String embedding,String rerank,int hits,long ms);
  @Select("SELECT * FROM knowledge_base WHERE user_id=#{user} AND id=#{id} FOR UPDATE")
  KnowledgeBase lock(long user,String id);
  @Select("""
    SELECT (SELECT COUNT(*) FROM knowledge_base WHERE user_id=#{user}) AS total_knowledge_bases,
      COUNT(*) AS total_documents, COUNT(CASE WHEN parsed THEN 1 END) AS parsed_documents,
      COUNT(CASE WHEN status='READY' THEN 1 END) AS ready_documents,COALESCE(SUM(file_size),0) AS total_storage_bytes
    FROM knowledge_document WHERE user_id=#{user} AND (#{base} IS NULL OR knowledge_base_id=#{base})
    """)
  Stats stats(long user,String base);
  record Counts(String id,long documents,long ready,long bytes) {}
  @Select("""
    <script>SELECT knowledge_base_id AS id,COUNT(*) AS documents,COUNT(CASE WHEN status='READY' THEN 1 END) AS ready,
    SUM(file_size) AS bytes FROM knowledge_document WHERE user_id=#{user} AND knowledge_base_id IN
    <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach> GROUP BY knowledge_base_id</script>
    """)
  java.util.List<Counts> counts(long user,java.util.List<String> ids);
  @Update("UPDATE knowledge_base SET updated_at=CURRENT_TIMESTAMP(3) WHERE user_id=#{user} AND id=#{id}")
  void touch(long user,String id);
  @Insert("INSERT INTO knowledge_turn(message_id,user_id,selection_json,sources_json,latency_ms,created_at) VALUES(#{id},#{user},#{selection},#{sources},#{latency},CURRENT_TIMESTAMP(3))")
  void saveTurn(String id,long user,String selection,String sources,long latency);
  @Select("SELECT selection_json FROM knowledge_turn WHERE user_id=#{user} AND message_id=#{id}")
  String selection(long user,String id);
  @Select("SELECT sources_json FROM knowledge_turn WHERE user_id=#{user} AND message_id=#{id}")
  String sources(long user,String id);
}
