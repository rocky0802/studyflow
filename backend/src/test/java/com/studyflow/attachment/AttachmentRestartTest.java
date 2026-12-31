package com.studyflow.attachment;

import com.baomidou.mybatisplus.autoconfigure.MybatisPlusAutoConfiguration;
import com.studyflow.attachment.parser.DocumentProcessor;
import com.studyflow.attachment.service.AttachmentService;
import com.studyflow.attachment.service.impl.AttachmentServiceImpl;
import com.studyflow.attachment.storage.AttachmentStorage;
import com.studyflow.common.ApiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jdbc.*;
import org.springframework.boot.autoconfigure.transaction.TransactionAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.unit.DataSize;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class AttachmentRestartTest {
  @MapperScan("com.studyflow.attachment.mapper") static class Mappers {}

  @Test void reopeningDatabasePreservesLinkedFilesAndSearchableChunks(@TempDir Path dir) {
    var limit=DataSize.ofMegabytes(2);
    var context=new ApplicationContextRunner()
        .withPropertyValues("spring.datasource.url=jdbc:h2:file:"+dir.resolve("db")+";MODE=MySQL;DATABASE_TO_LOWER=TRUE","studyflow.attachments.ttl-hours=24")
        .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class,JdbcTemplateAutoConfiguration.class,
            DataSourceTransactionManagerAutoConfiguration.class,TransactionAutoConfiguration.class,MybatisPlusAutoConfiguration.class))
        .withBean(AttachmentStorage.class,()->new AttachmentStorage(dir.toString(),dir.toString(),limit,limit,limit,10))
        .withUserConfiguration(Mappers.class,AttachmentServiceImpl.class,DocumentProcessor.class);
    String text="Durable study notes";
    context.run(app->{
      var db=app.getBean(JdbcTemplate.class);
      for(String sql:Files.readString(Path.of("src/main/resources/schema-h2.sql")).split(";")) if(!sql.isBlank()) db.execute(sql);
      db.update("INSERT INTO studyflow_users(id,email,provider) VALUES (1,'one@example.test','email')");
      db.update("INSERT INTO chat_conversations(id,user_id,title) VALUES('c',1,'history')");
      db.update("INSERT INTO chat_messages(id,conversation_id,role,content,status) VALUES('m','c','user','summarize','completed')");
      var service=app.getBean(AttachmentService.class);
      var id=service.upload(1,"notes.md",new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8))).id();
      for(int n=0;n<200 && !service.get(1,id).status().equals("READY");n++) Thread.sleep(50);
      app.getBean(TransactionTemplate.class).executeWithoutResult(s->service.bind(1,"m",service.ready(1,List.of(id))));
    });
    context.run(app->{
      var service=app.getBean(AttachmentService.class);
      var id=service.linked(1,"m").get(0).id();
      assertEquals(text,Files.readString(service.download(1,id).path()));
      assertTrue(service.context(service.ready(1,List.of(id)),"study",500).contains(text));
      assertTrue(service.linked(2,"m").isEmpty());
      assertThrows(ApiException.class,()->service.remove(1,id));
    });
  }
}
