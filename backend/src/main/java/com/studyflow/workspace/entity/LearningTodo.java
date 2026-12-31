package com.studyflow.workspace.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("learning_todo")
public class LearningTodo {
  @TableId public String id;
  public Long userId;
  public String title;
  public String description;
  public String priority;
  public String status;
  public Long scheduledAt;
  public Long dueAt;
  public Long completedAt;
  public String sourceType;
  public String sourceId;
  public Long createdAt;
  public Long updatedAt;
  public Boolean deleted;
}
