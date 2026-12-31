package com.studyflow.knowledge.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.studyflow.knowledge.entity.KnowledgeChunk;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface ChunkMapper extends BaseMapper<KnowledgeChunk> {
  @Delete("DELETE FROM knowledge_chunk WHERE user_id=#{user} AND document_id=#{document}")
  void clear(long user,String document);
  String CURRENT="""
    FROM knowledge_chunk c JOIN knowledge_document d ON d.id=c.document_id AND d.user_id=c.user_id
      AND d.knowledge_base_id=c.knowledge_base_id AND d.index_version=c.index_version
    WHERE c.user_id=#{user} AND c.knowledge_base_id=#{base}
    <choose><when test='key != null'>AND d.status='READY' AND d.model_key=#{key}</when>
    <otherwise>AND d.parsed=TRUE AND d.chunk_count&gt;0</otherwise></choose>
    <if test='page != null'>AND c.page_number=#{page}</if>
    <if test='section != null'>AND c.section=#{section}</if>
    <if test='docs.size()>0'>AND d.id IN <foreach collection='docs' item='v' open='(' separator=',' close=')'>#{v}</foreach></if>
    """;
  @Select("<script>SELECT c.* "+CURRENT+" AND c.id IN <foreach collection='ids' item='v' open='(' separator=',' close=')'>#{v}</foreach></script>")
  List<KnowledgeChunk> current(long user,String base,String key,List<String> docs,List<String> ids,Integer page,String section);
  @Select("<script>SELECT c.id "+CURRENT+"""
    AND (<foreach collection='terms' item='t' separator=' OR '>LOCATE(#{t},LOWER(c.content))>0</foreach>)
    ORDER BY <foreach collection='terms' item='t' separator=' + '>CASE WHEN LOCATE(#{t},LOWER(c.content))>0 THEN 1 ELSE 0 END</foreach> DESC,d.created_at,d.id,c.chunk_index LIMIT #{limit}
    </script>
    """)
  List<String> keywords(long user,String base,String key,List<String> docs,List<String> terms,int limit,Integer page,String section);
}
