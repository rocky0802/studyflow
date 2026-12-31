package com.studyflow.bot;

import com.baomidou.mybatisplus.autoconfigure.MybatisPlusAutoConfiguration;
import com.studyflow.bot.BotDtos.*;
import com.studyflow.bot.service.BotHistoryService;
import com.studyflow.bot.service.impl.BotHistoryServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jdbc.*;
import org.springframework.boot.autoconfigure.transaction.TransactionAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import java.nio.file.Path;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class BotHistoryRestartTest {
  @MapperScan("com.studyflow.bot.mapper")
  static class Mappers {}

  @Test void reopeningFileAfterServiceShutdownDoesNotRestoreDeletedHistory(@TempDir Path dir) {
    var context = new ApplicationContextRunner()
        .withPropertyValues("spring.datasource.url=jdbc:h2:file:" + dir.resolve("history") + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE")
        .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class, JdbcTemplateAutoConfiguration.class,
            DataSourceTransactionManagerAutoConfiguration.class, TransactionAutoConfiguration.class, MybatisPlusAutoConfiguration.class))
        .withUserConfiguration(Mappers.class, BotHistoryServiceImpl.class);
    context.run(app -> {
      var db = app.getBean(JdbcTemplate.class);
      BotHistoryIntegrationTest.initSchema(db);
      db.update("INSERT INTO studyflow_bot_logs(id,bot_id,level,event_type,message) VALUES ('old','a','INFO','EVENT','old')");
      db.update("INSERT INTO studyflow_bot_messages(id,bot_id,direction,chat_type,content,message_status) VALUES ('old','a','incoming','private','old','SUCCESS')");
      for (History kind : History.values()) {
        assertEquals(1, app.getBean(BotHistoryService.class).delete(1,kind,List.of("old")).deletedCount());
      }
    });
    context.run(app -> {
      var history = app.getBean(BotHistoryService.class);
      assertEquals(2, history.statistics(1).totalBots());
      for (History kind : History.values()) assertEquals(0,history.page(1,kind,Filter.bot(null),1,10).total());
      var db = app.getBean(JdbcTemplate.class);
      new BotRepository(db).log("a","INFO","EVENT","new");
      assertEquals("new",db.queryForObject("SELECT message FROM studyflow_bot_logs",String.class));
    });
  }
}
