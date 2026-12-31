package com.studyflow.bot.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.studyflow.bot.entity.BotRecord.Receipt;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface BotReceiptMapper extends BaseMapper<Receipt> {}
