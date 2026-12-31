package com.studyflow.chat.entity;

import com.baomidou.mybatisplus.annotation.*;
import com.fasterxml.jackson.annotation.JsonIgnore;

@TableName("chat_tool_settings")
public class ChatToolSettings {
  @TableId(type=IdType.INPUT) public Long userId;
  @TableField(updateStrategy=FieldStrategy.ALWAYS) public String optimizerModelId;
  public String searchProvider="tavily";
  public String baseUrl;
  @JsonIgnore @TableField(updateStrategy=FieldStrategy.ALWAYS) public String encryptedKey;
  public boolean enabled;
  public int resultCount=5;
  public int timeoutMs=8000;
  public String optimizerStyle="SMART";
  public String searchDepth="basic";
  public String language="all";
  public int safeSearch=1;
  public String timeRange="all";
  public boolean degradeOnFailure=true;
}
