package com.studyflow.chat.service;

import com.studyflow.common.ApiException;
import com.studyflow.logging.Events;
import com.studyflow.user.UserRepository;
import jakarta.validation.constraints.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ChatPreferences {
  public record Settings(@NotNull @Pattern(regexp="enter|ctrl-enter") String sendShortcut,
      @NotNull Boolean streaming,@NotNull Boolean autoTitle,@NotNull Boolean markdown,@NotNull Boolean math,
      @NotNull Boolean codeHighlight,@NotNull Boolean showModel,@NotNull Boolean showTokens,@NotNull Boolean showLatency,
      @NotNull @Size(max=8000) String systemPrompt,@DecimalMin("0") @DecimalMax("2") Double temperature,
      @DecimalMin("0") @DecimalMax("1") Double topP,@Min(256) @Max(2000000) Integer contextWindow,
      @Min(1) @Max(32768) Integer maxOutputTokens,@NotNull @Pattern(regexp="balanced|recent|full|smart") String contextStrategy,
      @NotNull @PositiveOrZero Long revision) {}
  public static final Settings DEFAULTS=new Settings("enter",true,true,true,true,true,true,false,false,"",null,null,null,null,"balanced",0L);
  private final JdbcTemplate db; private final UserRepository users;
  public ChatPreferences(JdbcTemplate db,UserRepository users){this.db=db;this.users=users;}
  public Settings get(long user){
    try{return db.query("""
      SELECT chat_send_shortcut,chat_streaming,chat_auto_title,chat_markdown,chat_math,chat_code_highlight,
      chat_show_model,chat_show_tokens,chat_show_latency,chat_system_prompt,chat_temperature,chat_top_p,chat_context_window,
      chat_max_output_tokens,chat_context_strategy,chat_revision FROM studyflow_user_preferences WHERE user_id=?""",
      (r,n)->new Settings(r.getString(1),r.getBoolean(2),r.getBoolean(3),r.getBoolean(4),r.getBoolean(5),r.getBoolean(6),
      r.getBoolean(7),r.getBoolean(8),r.getBoolean(9),r.getString(10),nullableDouble(r,11),nullableDouble(r,12),nullableInt(r,13),
      nullableInt(r,14),r.getString(15),r.getLong(16)),user).stream().findFirst().orElse(DEFAULTS);
    }catch(RuntimeException ex){Events.error("chat_settings","read_failed",ex);throw ex;}
  }
  private static Double nullableDouble(java.sql.ResultSet r,int i)throws java.sql.SQLException{double v=r.getDouble(i);return r.wasNull()?null:v;}
  private static Integer nullableInt(java.sql.ResultSet r,int i)throws java.sql.SQLException{int v=r.getInt(i);return r.wasNull()?null:v;}
  @Transactional public Settings save(long user,Settings p){
    users.lock(user);db.update("INSERT INTO studyflow_user_preferences(user_id) SELECT ? WHERE NOT EXISTS (SELECT 1 FROM studyflow_user_preferences WHERE user_id=?)",user,user);
    Settings old=get(user);if(!old.revision().equals(p.revision()))throw new ApiException(409,"CHAT_SETTINGS_CHANGED","对话设置已更新，请重新加载后再保存");
    db.update("""
      UPDATE studyflow_user_preferences SET chat_send_shortcut=?,chat_streaming=?,chat_auto_title=?,chat_markdown=?,chat_math=?,
      chat_code_highlight=?,chat_show_model=?,chat_show_tokens=?,chat_show_latency=?,chat_system_prompt=?,chat_temperature=?,chat_top_p=?,
      chat_context_window=?,chat_max_output_tokens=?,chat_context_strategy=?,chat_revision=chat_revision+1 WHERE user_id=?""",
      p.sendShortcut(),p.streaming(),p.autoTitle(),p.markdown(),p.math(),p.codeHighlight(),p.showModel(),p.showTokens(),p.showLatency(),
      p.systemPrompt(),p.temperature(),p.topP(),p.contextWindow(),p.maxOutputTokens(),p.contextStrategy(),user);
    return get(user);
  }
  @Transactional public Settings reset(long user,long revision){
    return save(user,new Settings("enter",true,true,true,true,true,true,false,false,"",null,null,null,null,"balanced",revision));
  }
}
