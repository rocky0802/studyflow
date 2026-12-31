package com.studyflow.bot.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.studyflow.bot.BotDtos.BotStatistics;
import com.studyflow.bot.entity.BotRecord.Message;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface BotMessageMapper extends BaseMapper<Message> {
  @Select("SELECT UNIX_TIMESTAMP(CURRENT_TIMESTAMP(3)) * 1000")
  long mysqlTimeMillis();

  @Select("SELECT id FROM studyflow_bots WHERE user_id=#{user} AND deleted_at IS NULL")
  List<String> owned(long user);

  @Select("""
      SELECT COUNT(*), COALESCE(SUM(CASE WHEN direction='outgoing' AND message_status IN ('SENT','SUCCESS') THEN 1 ELSE 0 END),0),
        COALESCE(SUM(CASE WHEN direction='outgoing' AND message_status='FAILED' THEN 1 ELSE 0 END),0),
        COALESCE(SUM(input_tokens),0), COALESCE(SUM(output_tokens),0),
        AVG(CASE WHEN direction='outgoing' AND message_status IN ('SENT','SUCCESS') AND model_id IS NOT NULL AND latency_ms>=0 THEN latency_ms END)
      FROM studyflow_bot_messages WHERE bot_id=#{botId}
      """)
  BotStatistics statistics(String botId);
}
