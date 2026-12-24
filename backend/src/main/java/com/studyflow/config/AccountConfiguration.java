package com.studyflow.config;

import com.studyflow.auth.UserIdGenerator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class AccountConfiguration {
  @Bean public UserIdGenerator userIdGenerator() { return new UserIdGenerator(); }
  @Bean public PasswordEncoder accountPasswordEncoder() { return new BCryptPasswordEncoder(); }
}
