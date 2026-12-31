package com.studyflow.config;

import org.apache.coyote.http11.Http11Nio2Protocol;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "studyflow.server.tomcat-nio2", havingValue = "true")
class TomcatConnectorConfiguration {
  @Bean
  WebServerFactoryCustomizer<TomcatServletWebServerFactory> useNio2Connector() {
    return factory -> factory.setProtocol(Http11Nio2Protocol.class.getName());
  }
}
