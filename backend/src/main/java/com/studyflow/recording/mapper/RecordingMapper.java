package com.studyflow.recording.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.studyflow.recording.entity.Recording;
import java.util.Map;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 录音持久层。新模块统一走 MyBatis-Plus，复杂聚合才写注解 SQL。 */
public interface RecordingMapper extends BaseMapper<Recording> {

  @Select("""
      SELECT COUNT(*) AS total,
             COALESCE(SUM(duration_ms), 0) AS duration_ms,
             COALESCE(SUM(CASE WHEN transcription_status = 'completed' THEN 1 ELSE 0 END), 0) AS transcribed,
             COALESCE(SUM(CASE WHEN summary_status = 'completed' THEN 1 ELSE 0 END), 0) AS summarized
        FROM studyflow_recordings
       WHERE user_id = #{userId}
      """)
  Map<String, Object> statistics(@Param("userId") long userId);
}
