package com.studyflow.recording.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.studyflow.recording.entity.Recording;
import com.studyflow.recording.vo.RecordingView.Statistics;
import org.apache.ibatis.annotations.*;

@Mapper
public interface RecordingMapper extends BaseMapper<Recording> {
  @Select("""
      SELECT COUNT(*) AS total, COALESCE(SUM(duration_ms),0) AS durationMs,
        COUNT(transcript_text) AS transcribed, COUNT(COALESCE(summary_text,points_text,outline_text)) AS summarized
      FROM studyflow_recordings WHERE user_id=#{user} AND audio_key IS NOT NULL
      """)
  Statistics statistics(long user);

  @Select("SELECT COUNT(*) FROM studyflow_notes WHERE user_id=#{user} AND id=#{note}")
  int linkedNote(@Param("user") long user, @Param("note") String note);
}
