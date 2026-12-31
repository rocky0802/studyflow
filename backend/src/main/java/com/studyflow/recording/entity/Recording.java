package com.studyflow.recording.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.time.Instant;

@TableName("studyflow_recordings")
public class Recording {
  @TableId(type=IdType.INPUT) public String id;
  public long userId,durationMs,sizeBytes;
  public String title,course,scene,language,mimeType,audioKey,bookmarksJson;
  public String transcriptionStatus,transcriptText,transcriptLanguage,summaryStatus,summaryText,pointsText,outlineText,noteId;
  @TableField(select=false,insertStrategy=FieldStrategy.NEVER,updateStrategy=FieldStrategy.NEVER)
  public Boolean hasAiResults;
  @TableField(select=false,insertStrategy=FieldStrategy.NEVER,updateStrategy=FieldStrategy.NEVER)
  public Boolean hasTranscript;
  public String taskId,taskType,asrModel,textModel,lastError;
  public Long elapsedMs;
  public Instant createdAt,updatedAt,taskStarted;
}
