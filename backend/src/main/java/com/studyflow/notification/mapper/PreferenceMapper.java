package com.studyflow.notification.mapper;

import org.apache.ibatis.annotations.*;

@Mapper
public interface PreferenceMapper {
  record Row(boolean enabled,boolean email,boolean qq,String options) {}
  @Select("SELECT notification_enabled AS enabled,email_notification AS email,qq_notification AS qq,notification_options AS `options` FROM studyflow_user_preferences WHERE user_id=#{user}")
  Row find(long user);
  @Insert("""
      INSERT INTO studyflow_user_preferences(user_id,notification_enabled,email_notification,qq_notification,notification_options)
      VALUES(#{user},#{enabled},#{email},#{qq},#{options}) ON DUPLICATE KEY UPDATE
      notification_enabled=#{enabled},email_notification=#{email},qq_notification=#{qq},notification_options=#{options}
      """)
  void save(long user,boolean enabled,boolean email,boolean qq,String options);
}
