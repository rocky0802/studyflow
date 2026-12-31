package com.studyflow.learning;

import com.studyflow.common.ApiException;
import com.studyflow.logging.Events;
import com.studyflow.user.UserRepository;
import jakarta.validation.constraints.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LearningPreferences {
  public record Settings(@NotNull @Min(5) @Max(600) Integer dailyGoalMinutes,
      @NotNull @Pattern(regexp="adaptive|step-by-step|socratic|case-based|direct") String teachingStyle,
      @NotNull @Pattern(regexp="brief|balanced|detailed") String summaryDetail,
      @NotNull @Pattern(regexp="outline|structured-notes|table|qa") String knowledgeFormat,
      @NotNull @Pattern(regexp="(?:[01][0-9]|2[0-3]):[0-5][0-9]") String reviewTime,
      @NotNull Boolean autoKnowledgePoints,@NotNull Boolean autoReviewSuggestions,boolean memoryConsent,
      @NotNull @PositiveOrZero Long revision,String timezone) {}
  static final Settings DEFAULTS=new Settings(60,"step-by-step","balanced","outline","20:00",false,true,false,0L,"Asia/Shanghai");
  private final JdbcTemplate db;
  private final UserRepository users;
  public LearningPreferences(JdbcTemplate db,UserRepository users) {this.db=db;this.users=users;}

  public Settings get(long user) {
    try {
      return db.query("""
          SELECT daily_study_goal_minutes,teaching_style,summary_detail_level,knowledge_output_format,review_reminder_time,
            auto_generate_knowledge_points,auto_generate_review_suggestions,learning_memory_enabled,learning_revision,timezone
          FROM studyflow_user_preferences WHERE user_id=?
          """,(r,n)->new Settings(r.getInt(1),r.getString(2),r.getString(3),r.getString(4),r.getString(5),
              r.getBoolean(6),r.getBoolean(7),r.getBoolean(8),r.getLong(9),r.getString(10)),user).stream().findFirst().orElse(DEFAULTS);
    } catch(RuntimeException ex) { Events.error("learning","read_failed",ex);throw ex; }
  }

  Settings lock(long user) {
    users.lock(user);
    db.update("INSERT INTO studyflow_user_preferences(user_id) VALUES (?) ON DUPLICATE KEY UPDATE user_id=user_id",user);
    return get(user);
  }

  @Transactional public Settings save(long user,Settings input) { return write(user,input,input.revision(),false); }
  @Transactional public Settings reset(long user,long revision) { return write(user,DEFAULTS,revision,true); }
  private Settings write(long user,Settings p,long expected,boolean reset) {
    try {return persist(user,p,expected,reset);}
    catch(org.springframework.dao.DataAccessException e) {Events.error("learning","save_failed",e);throw e;}
  }
  private Settings persist(long user,Settings p,long expected,boolean reset) {
    validateGoal(p.dailyGoalMinutes());
    var current=lock(user);
    if(current.revision()!=expected) throw conflict();
    // Consent has its own endpoint. A stale form or imported settings must never grant it.
    db.update("""
        UPDATE studyflow_user_preferences SET daily_study_goal_minutes=?,teaching_style=?,summary_detail_level=?,
          knowledge_output_format=?,review_reminder_time=?,auto_generate_knowledge_points=?,auto_generate_review_suggestions=?,
          learning_revision=learning_revision+1 WHERE user_id=?
        """,p.dailyGoalMinutes(),p.teachingStyle(),p.summaryDetail(),p.knowledgeFormat(),p.reviewTime(),
        p.autoKnowledgePoints(),p.autoReviewSuggestions(),user);
    if(reset && current.memoryConsent()) consent(user,false);
    syncGoal(user,p.dailyGoalMinutes());
    return get(user);
  }

  void consent(long user,boolean enabled) {
    db.update("UPDATE studyflow_user_preferences SET learning_memory_enabled=?,learning_revision=learning_revision+1 WHERE user_id=?",enabled,user);
    db.update("UPDATE user_memory_summary SET generation=generation+1,version=version+1,last_attempt=0,status=CASE WHEN summary='' THEN 'EMPTY' ELSE 'READY' END WHERE user_id=?",user);
    invalidateSuggestions(user);
  }

  @Transactional public void goal(long user,int minutes) {
    validateGoal(minutes);
    if(lock(user).dailyGoalMinutes()==minutes) return;
    db.update("UPDATE studyflow_user_preferences SET daily_study_goal_minutes=?,learning_revision=learning_revision+1 WHERE user_id=?",minutes,user);
    syncGoal(user,minutes);
  }
  private void syncGoal(long user,int minutes) {
    db.update("UPDATE studyflow_user_learning_profiles SET daily_target_minutes=? WHERE user_id=?",minutes,user);
    invalidateSuggestions(user);
  }
  public void invalidateSuggestions(long user) {db.update("DELETE FROM learning_daily_suggestion WHERE user_id=?",user);}
  static void validateGoal(int minutes) {
    if(minutes<5 || minutes>600 || minutes%5!=0) throw ApiException.invalid("每日学习目标应为 5 至 600 分钟，步长为 5");
  }
  static ApiException conflict() {
    Events.warn("learning","version_conflict",null);
    return new ApiException(409,"LEARNING_CHANGED","数据已更新，请重新加载后再操作");
  }

  public static String instructions(Settings p) {
    String style=switch(p.teachingStyle()) {
      case "adaptive" -> "根据问题难度和已知学习背景调整讲解深度";
      case "socratic" -> "先用启发式问题引导思考，再逐步提供提示";
      case "case-based" -> "从具体案例出发，再归纳原理";
      case "direct" -> "直接给出结论，再简要说明依据";
      default -> "分步骤讲解，每步说明关键依据";
    };
    String detail=switch(p.summaryDetail()) {case "brief" -> "简洁，仅保留核心结论";case "detailed" -> "详细，包含原理、例子和易错点";default -> "适中，保留要点和关键解释";};
    String format=switch(p.knowledgeFormat()) {case "table" -> "Markdown 表格";case "qa" -> "问答卡片";case "structured-notes" -> "结构化笔记";default -> "分层提纲";};
    return "默认教学方式："+style+"。总结详略："+detail+"。整理知识点时默认使用"+format+"。用户当前的具体要求优先。\n";
  }
}
