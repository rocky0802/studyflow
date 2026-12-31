package com.studyflow.model.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.studyflow.model.entity.ImageTask;
import org.apache.ibatis.annotations.*;

@Mapper
public interface ImageTaskMapper extends BaseMapper<ImageTask> {
  @Update("UPDATE ai_image_tasks SET status='RUNNING',expires_at=#{expires} WHERE id=#{id} AND status='PENDING'")
  int start(String id,java.time.Instant expires);

  @Update("""
      UPDATE ai_image_tasks SET status=#{status},error_code=#{code},error_message=#{message},latency_ms=#{ms},result_json=#{output}
      WHERE id=#{id} AND user_id=#{user} AND status IN ('PENDING','RUNNING')
      """)
  int finish(String id,long user,String status,String code,String message,long ms,String output);
}
