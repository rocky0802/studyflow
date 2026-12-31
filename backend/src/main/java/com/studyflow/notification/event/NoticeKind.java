package com.studyflow.notification.event;

public enum NoticeKind {
  REMINDER("study","info","学习任务提醒"),
  STUDY_REMINDER("study","info","学习任务提醒","REMINDER"),
  STUDY_DEADLINE("study","warning","学习任务即将到期","REMINDER"),
  STUDY_OVERDUE("study","warning","学习任务已逾期","REMINDER"),
  STUDY_DIGEST("study","info","今日学习计划提醒","REMINDER"),
  STUDY_DRAFT("study","success","AI 学习计划草稿已生成","PLAN_CREATED"),
  STUDY_AUTO_FAILED("study","warning","AI 自动规划未完成","PLAN_CREATED"),
  PLAN_CREATED("study","info","学习计划已创建"),
  NOTE_CREATED("study","info","学习笔记已创建"),
  KNOWLEDGE_SUMMARIZED("study","success","笔记核心知识点总结完成"),
  TASK_SUCCESS("scheduled_task","success","定时任务执行完成"),
  TASK_FAILURE("scheduled_task","error","定时任务执行失败"),
  TASK_AUTH("scheduled_task","error","定时任务认证异常","TASK_FAILURE"),
  TASK_REPEATED("scheduled_task","warning","定时任务连续失败","TASK_FAILURE"),
  PARSED("knowledge","info","知识库文档解析完成"),
  INDEXED("knowledge","success","知识库索引构建完成"),
  KNOWLEDGE_FAILED("knowledge","error","知识库处理失败"),
  INDEX_FAILED("knowledge","error","知识库索引构建失败","KNOWLEDGE_FAILED"),
  BATCH("knowledge","info","本批资料已处理完毕"),
  TRANSCRIBED("recording","success","对话音频转录完成"),
  TRANSCRIPTION_FAILED("recording","error","对话音频转录失败"),
  RECORDING_DONE("recording","success","智能录音处理完成"),
  RECORDING_FAILED("recording","error","智能录音处理失败"),
  OCR_DONE("ocr","success","知识库图像识别完成"),
  OCR_FAILED("ocr","error","知识库图像识别失败"),
  CHAT_DONE("chat","success","长时间对话生成完成"),
  IMAGE_DONE("chat","success","图片生成完成"),
  EDIT_DONE("chat","success","图片编辑完成","IMAGE_DONE"),
  IMAGE_FAILED("chat","error","图片生成或编辑失败"),
  MODEL_DOWN("model","error","模型服务异常"),
  MODEL_AUTH("model","error","模型服务认证失败","MODEL_DOWN"),
  MODEL_QUOTA("model","warning","模型服务额度不足","MODEL_DOWN"),
  MODEL_UP("model","success","模型服务已恢复","MODEL_DOWN"),
  BOT_DOWN("bot","warning","QQ Bot 连接异常"),
  BOT_AUTH("bot","error","QQ Bot 认证失败","BOT_DOWN"),
  BOT_UP("bot","success","QQ Bot 连接已恢复","BOT_DOWN"),
  MAIL_NEW("mail","info","收到新邮件"),
  MAIL_FAILED("mail","error","邮件发送失败"),
  MAIL_CONNECTION("mail","warning","邮箱连接失败"),
  MAIL_AUTH("mail","error","邮箱认证失效","MAIL_CONNECTION"),
  PASSWORD_CHANGED("system","security","账号密码已修改"),
  EMAIL_CHANGED("system","security","账号邮箱已变更"),
  EMAIL_VERIFIED("system","security","账号邮箱已验证"),
  QQ_UNBOUND("system","security","账号已解除 QQ 绑定"),
  EMAIL_TEST("system","info","邮件通知测试");

  public final String module, level, title, preference;
  NoticeKind(String module,String level,String title) { this(module,level,title,null); }
  NoticeKind(String module,String level,String title,String key) {
    this.module=module;this.level=level;this.title=title;this.preference=key==null?name():key;
  }
  public boolean security() { return level.equals("security"); }
  public boolean configurable() { return !security() && this!=EMAIL_TEST && preference.equals(name()); }
}
