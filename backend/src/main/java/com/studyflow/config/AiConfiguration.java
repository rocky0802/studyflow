package com.studyflow.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import java.util.concurrent.Executor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;
import java.util.List;

@Configuration
public class AiConfiguration {
  @Bean public FilterRegistrationBean<CorsFilter> aiCors(@Value("${studyflow.frontend-url}") String origin) {
    var config=new CorsConfiguration();config.setAllowedOrigins(List.of(origin));
    config.setAllowedMethods(List.of("GET","POST","PUT","PATCH","DELETE","OPTIONS"));
    config.setAllowedHeaders(List.of("Authorization","Content-Type","Accept"));
    config.setExposedHeaders(List.of("X-Trace-ID","X-Request-ID"));
    var source=new UrlBasedCorsConfigurationSource();source.registerCorsConfiguration("/api/ai/**",config);source.registerCorsConfiguration("/api/chat/**",config);
    var bean=new FilterRegistrationBean<>(new CorsFilter(source));bean.addUrlPatterns("/api/ai/*","/api/chat/*");bean.setOrder(org.springframework.core.Ordered.HIGHEST_PRECEDENCE+1);return bean;
  }
  @Bean("imageExecutor")
  public ThreadPoolTaskExecutor imageExecutor() {
    var executor=new ThreadPoolTaskExecutor();
    executor.setCorePoolSize(3); executor.setMaxPoolSize(3); executor.setQueueCapacity(6);
    executor.setThreadNamePrefix("studyflow-image-");
    executor.setTaskDecorator(com.studyflow.logging.Trace::wrap);
    return executor;
  }
  @Bean("aiExecutor")
  public Executor aiExecutor() {
    var executor = new ThreadPoolTaskExecutor();
    executor.setCorePoolSize(4); executor.setMaxPoolSize(16); executor.setQueueCapacity(32);
    executor.setTaskDecorator(com.studyflow.logging.Trace::wrap);
    executor.setThreadNamePrefix("studyflow-ai-"); executor.setWaitForTasksToCompleteOnShutdown(false); executor.initialize();
    return executor;
  }
}
