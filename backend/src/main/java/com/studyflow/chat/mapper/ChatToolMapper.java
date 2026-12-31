package com.studyflow.chat.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.studyflow.chat.entity.ChatToolSettings;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ChatToolMapper extends BaseMapper<ChatToolSettings> {}
