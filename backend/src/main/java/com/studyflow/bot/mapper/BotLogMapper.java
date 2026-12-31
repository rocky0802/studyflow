package com.studyflow.bot.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.studyflow.bot.entity.BotRecord.Log;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface BotLogMapper extends BaseMapper<Log> {}
