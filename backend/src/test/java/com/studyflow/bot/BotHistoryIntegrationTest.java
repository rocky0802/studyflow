package com.studyflow.bot;

import com.fasterxml.jackson.databind.*;
import com.studyflow.bot.BotDtos.*;
import com.studyflow.bot.service.BotHistoryService;
import com.studyflow.common.ApiException;
import com.studyflow.model.client.AiModelClient;
import com.studyflow.model.entity.*;
import com.studyflow.model.service.ModelService;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import java.nio.file.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"spring.datasource.url=jdbc:h2:mem:botHistory;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
    "spring.datasource.driver-class-name=org.h2.Driver","spring.datasource.username=sa","spring.datasource.password=",
    "spring.flyway.enabled=false","spring.sql.init.mode=never"})
@AutoConfigureMockMvc
public class BotHistoryIntegrationTest {
  @Autowired JdbcTemplate db;
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired BotHistoryService history;
  @Autowired BotService bots;
  @MockBean QqOfficialBotService qq;
  @MockBean QqOfficialGatewayManager gateway;
  @MockBean ModelService models;
  @MockBean com.studyflow.tasks.TaskScheduler scheduler;
  AiModelClient client;
  final String auth="Bearer "+"a".repeat(64);

  static void initSchema(JdbcTemplate db) throws Exception {
    db.execute("DROP ALL OBJECTS");
    Path resources=Path.of("src/main/resources");
    for(String sql:Files.readString(resources.resolve("schema-h2.sql")).split(";")) if(!sql.isBlank()) db.execute(sql);
    initBotTables(db);
    db.update("INSERT INTO studyflow_users(id,email) VALUES (1,'a@example.test'),(2,'b@example.test')");
    db.update("INSERT INTO ai_providers(id,user_id,name,provider_type,base_url,endpoint_type) VALUES ('p',1,'p','custom','https://example.test','test')");
    db.update("INSERT INTO ai_models(id,provider_id,model_id,display_name,model_type) VALUES ('m','p','chat','chat','CHAT')");
    db.update("INSERT INTO studyflow_bots(id,user_id,bot_code,name,protocol,actual_status,model_id) VALUES ('a',1,'a','A','QQ_OFFICIAL','RUNNING','m'),('b',2,'b','B','QQ_OFFICIAL','RUNNING',NULL),('c',1,'c','C','QQ_OFFICIAL','STOPPED',NULL)");
  }

  public static void initBotTables(JdbcTemplate db) throws Exception {
    Path resources=Path.of("src/main/resources");
    for(String name:List.of("V4__qq_bot_module.sql","V7__qq_official_bot_support.sql",
        "V8__qq_bot_runtime_configuration.sql","V9__qq_bot_callback_signature.sql")) {
      String ddl=Files.readString(resources.resolve("db/migration/"+name)).replace(" CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci","");
      for(String sql:ddl.split(";")) {
        if(sql.strip().startsWith("CREATE TABLE")) db.execute(sql);
        // H2 needs the MySQL connection migration split into individual ADD statements.
        if(sql.strip().startsWith("ALTER TABLE studyflow_bot_connections")) {
          for(String line:sql.lines().map(String::strip).toList()) if(line.startsWith("ADD COLUMN "))
            db.execute("ALTER TABLE studyflow_bot_connections "+line.replaceFirst(",$", ""));
        }
      }
    }
    db.execute("ALTER TABLE studyflow_bot_messages ADD sender_name VARCHAR(128)");
    db.execute("ALTER TABLE studyflow_bot_messages ADD event_at TIMESTAMP(3)");
    db.execute("ALTER TABLE studyflow_bot_messages ADD reply_to_id VARCHAR(36)");
  }

  @Autowired QqBindingService bindings;
  @Test void persistedRunningIsNotAnActiveGateway() {
    db.update("UPDATE studyflow_bots SET desired_state='RUNNING' WHERE id='a'");
    var option=bindings.options(1).stream().filter(b->b.botId().equals("a")).findFirst().orElseThrow();
    assertFalse(option.available());
    assertTrue(option.reason().contains("未连接"));
    assertEquals(0,history.statistics(1).onlineBots());
    assertThrows(ApiException.class,()->bindings.issue(1,"a"));
    assertThrows(ApiException.class,()->bindings.issue(1,"b"));
  }
  @Test void heartbeatRequiresRecentNonFutureInstant() {
    var now=Instant.now();
    assertTrue(QqOfficialGatewayManager.fresh(now.minusMillis(59999),now,30000));
    assertFalse(QqOfficialGatewayManager.fresh(now.minusSeconds(60),now,30000));
    assertFalse(QqOfficialGatewayManager.fresh(now.plusMillis(1),now,30000));
  }
  @BeforeEach void init() throws Exception {
    initSchema(db);
    db.update("INSERT INTO studyflow_tokens(token,email,expires_at) VALUES (?,'a@example.test',?)",auth.substring(7),Timestamp.from(Instant.now().plusSeconds(600)));
    client=mock(AiModelClient.class);
    when(models.available(1,"m")).thenReturn(new AiModel("m","p","chat","chat","CHAT",true,null,null,null,null,null,null,null,null,0,null,null));
    when(models.client(any())).thenReturn(client);
    when(client.chat(any(),any(),any())).thenReturn(new AiModelClient.ChatOutput("answer","",null));
  }

  private void insert(String kind,String id,String bot,Instant at) {
    if(kind.equals("logs")) db.update("INSERT INTO studyflow_bot_logs(id,bot_id,level,event_type,message,created_at) VALUES (?,?,'INFO','EVENT',?,?)",id,bot,id,Timestamp.from(at));
    else db.update("INSERT INTO studyflow_bot_messages(id,bot_id,direction,chat_type,content,message_status,created_at) VALUES (?,?,'incoming','private',?,'SUCCESS',?)",id,bot,id,Timestamp.from(at));
  }

  @Test void deletesAreScopedAtomicAndUseSnapshotForBothKinds() throws Exception {
    for(String kind:List.of("logs","messages")) {
      String path="/api/bots/"+kind;
      Instant before=Instant.now().minusSeconds(5);
      for(String id:List.of("one","two","three","match","other")) insert(kind,id,"a",before.minusSeconds(1));
      insert(kind,"foreign","b",before.minusSeconds(1)); insert(kind,"second","c",before.minusSeconds(1));
      insert(kind,"new","a",before.plusSeconds(1));
      mvc.perform(get(path+"/page").header("Authorization",auth).param("pageSize","2").param("botId","a"))
          .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(6)).andExpect(jsonPath("$.data.items[0].id").value("new"));
      mvc.perform(get(path).header("Authorization",auth)).andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(7));
      if(kind.equals("messages")) {
        mvc.perform(get(path+"/one").header("Authorization",auth)).andExpect(status().isOk()).andExpect(jsonPath("$.data.content").value("one"));
        mvc.perform(get(path+"/foreign").header("Authorization",auth)).andExpect(status().isNotFound());
      }
      mvc.perform(delete(path+"/one").header("Authorization",auth)).andExpect(status().isOk()).andExpect(jsonPath("$.data.deletedCount").value(1));
      mvc.perform(post(path+"/batch-delete").header("Authorization",auth).contentType(MediaType.APPLICATION_JSON)
          .content("{\"ids\":[\"two\",\"foreign\"]}")).andExpect(status().isNotFound());
      mvc.perform(post(path+"/batch-delete").header("Authorization",auth).contentType(MediaType.APPLICATION_JSON)
          .content("{\"ids\":[\"two\",\"three\"]}")).andExpect(status().isOk()).andExpect(jsonPath("$.data.deletedCount").value(2));
      var k=History.valueOf(kind);
      assertThrows(ApiException.class,()->history.clear(1,k,new Clear(Scope.FILTERED,before,null)));
      assertThrows(ApiException.class,()->history.clear(1,k,new Clear(Scope.BOT,before,Filter.bot("b"))));
      mvc.perform(post(path+"/clear").header("Authorization",auth).contentType(MediaType.APPLICATION_JSON)
          .content(json.writeValueAsBytes(Map.of("scope","FILTERED","before",before,"filter",Map.of("keyword","match")))))
          .andExpect(status().isOk()).andExpect(jsonPath("$.data.deletedCount").value(1));
      assertEquals(1,history.clear(1,k,new Clear(Scope.BOT,before,Filter.bot("a"))).deletedCount());
      assertEquals(1,history.clear(1,k,new Clear(Scope.ALL,before,null)).deletedCount());
      assertEquals(1,history.page(1,k,Filter.bot(null),9,10).total());
      assertEquals(1,history.page(2,k,Filter.bot(null),1,10).total());
      assertEquals(Set.of("foreign","new"),new HashSet<>(db.queryForList("SELECT id FROM studyflow_bot_"+kind,String.class)));
    }
    assertThrows(ApiException.class,()->history.detail(1,"foreign"));
    assertEquals(1,history.statistics(1).messageCount());
    db.update("DELETE FROM studyflow_tokens");
    String token="b".repeat(64);
    db.update("INSERT INTO studyflow_tokens(token,email,expires_at) VALUES (?,'a@example.test',?)",token,Timestamp.from(Instant.now().plusSeconds(600)));
    for(String kind:List.of("logs","messages")) {
      mvc.perform(get("/api/bots/"+kind+"/page").header("Authorization","Bearer "+token))
          .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1)).andExpect(jsonPath("$.data.items[0].id").value("new"));
    }
  }

  @Test void shanghaiMidnightAndSuccessfulReplyAverage() {
    var zone=ZoneId.of("Asia/Shanghai"); Instant start=LocalDate.now(zone).atStartOfDay(zone).toInstant();
    insert("messages","previous","a",start.minusMillis(1)); insert("messages","first","a",start);
    insert("messages","next","a",start.plusSeconds(86400)); insert("messages","foreign","b",start);
    for(String state:List.of("SENT","FAILED","IGNORED")) {
      insert("messages",state,"a",start.plusSeconds(1));
      db.update("UPDATE studyflow_bot_messages SET direction=?,message_status=?,model_id='m',latency_ms=? WHERE id=?",
          state.equals("IGNORED")?"incoming":"outgoing",state,state.equals("SENT")?14458:5,state);
    }
    assertEquals(new Statistics(2,0,2,14458L,1,1,6),history.statistics(1));
    assertEquals(1,history.statistics(1,"a").successfulMessages());
    history.delete(1,History.messages,List.of("SENT"));
    assertEquals(1,history.statistics(1).todayMessages()); assertNull(history.statistics(1).averageResponseMs());
  }

  private JsonNode event(String id) throws Exception {
    return json.readTree("""
      {"id":"%s","author":{"user_openid":"private12345678"},"content":"Hi","timestamp":"%s"}
      """.formatted(id,OffsetDateTime.now(ZoneOffset.ofHours(8)).withNano(0)));
  }
  private void online(String id) {
    db.update("UPDATE studyflow_bots SET desired_state='RUNNING' WHERE id=?",id);
    when(gateway.health(1L,id)).thenReturn(new QqOfficialGatewayManager.Health(true,Instant.now(),Instant.now(),null));
  }
  @Test void selectionChecksOwnerAndPrivateCapability() throws Exception {
    online("a"); online("c");
    db.update("INSERT INTO studyflow_bot_connections(id,bot_id,app_id) VALUES ('ca','a','app1'),('cc','c','app2')");
    String path="/api/users/me/bindings/qq";
    mvc.perform(get(path+"/bots").header("Authorization",auth)).andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(2));
    assertThrows(ApiException.class,()->bindings.issue(1));
    assertThrows(ApiException.class,()->bindings.issue(1,"b"));
    assertEquals("c",bindings.issue(1,"c").botId());
    db.update("UPDATE studyflow_bots SET private_chat_enabled=false WHERE id='c'");
    assertTrue(assertThrows(ApiException.class,()->bindings.issue(1,"c")).getMessage().contains("私聊"));
    var issued=bindings.issue(1);
    assertEquals("a",issued.botId()); assertEquals(300,Duration.between(issued.serverNow(),issued.expiresAt()).getSeconds());
    for(int i=0;i<10;i++)assertFalse(bindings.consume(1,bots.get(1,"a"),"user1","绑定StudyFlow wrong"));
    assertFalse(bindings.consume(1,bots.get(1,"a"),"user1",issued.command()));
  }
  private String terminal(String external) throws Exception {
    for(int i=0;i<150;i++) {
      var rows=db.queryForList("SELECT id FROM studyflow_bot_messages WHERE external_message_id=? AND message_status NOT IN ('RECEIVED','PROCESSING')",String.class,external);
      if(!rows.isEmpty()) return rows.get(0);
      Thread.sleep(20);
    }
    throw new AssertionError("message never completed");
  }

  @Test void concurrentEventsAndReplayAfterDeletionSendOnlyOnce() throws Exception {
    online("a");
    JsonNode data=event("m-1");
    var calls=java.util.stream.IntStream.range(0,4).mapToObj(i->CompletableFuture.supplyAsync(()->bots.acceptOfficial("a",1,"C2C_MESSAGE_CREATE",data))).toList();
    assertEquals(1,calls.stream().map(CompletableFuture::join).filter("accepted"::equals).count());
    String id=terminal("m-1"); var view=history.detail(1,id);
    assertEquals("success",view.status()); assertEquals("answer",view.reply()); assertNotNull(view.responseTimeMs());
    assertEquals("QQ 用户 · ****5678",view.senderDisplayName()); assertEquals(OffsetDateTime.parse(data.path("timestamp").asText()).toInstant(),view.eventAt());
    history.delete(1,History.messages,List.of(id));
    assertEquals("duplicate",bots.acceptOfficial("a",1,"C2C_MESSAGE_CREATE",data));
    verify(qq).send("a",1,"private","private12345678","C2C_MESSAGE_CREATE","m-1","answer");
    verify(client).chat(any(),any(),any());
  }

  @Test void invalidAttachmentsMissingModelAndFailuresTerminateSafely() throws Exception {
    online("a");
    assertEquals("ignored",bots.acceptOfficial("a",1,"FRIEND_ADD",event("x")));
    assertEquals("ignored",bots.acceptOfficial("a",1,"C2C_MESSAGE_CREATE",json.readTree("{}")));
    assertEquals("ignored",bots.acceptOfficial("a",1,"C2C_MESSAGE_CREATE",json.readTree("{\"id\":\"media\",\"attachments\":[{}]}")));
    assertEquals("ignored",history.detail(1,terminal("media")).status());
    assertEquals("ignored",bots.acceptOfficial("a",1,"C2C_MESSAGE_CREATE",json.readTree("{\"id\":\"bad\",\"author\":null,\"content\":{}}")));
    assertEquals("MISSING_TARGET",history.detail(1,terminal("bad")).errorCode());
    when(client.chat(any(),any(),any())).thenThrow(new RuntimeException("do-not-log")).thenReturn(new AiModelClient.ChatOutput(" ","",null)).thenReturn(new AiModelClient.ChatOutput("ok","",null));
    bots.acceptOfficial("a",1,"C2C_MESSAGE_CREATE",event("fail"));
    assertEquals("failed",history.detail(1,terminal("fail")).status());
    bots.acceptOfficial("a",1,"C2C_MESSAGE_CREATE",event("empty"));
    assertEquals("EMPTY_MODEL_REPLY",history.detail(1,terminal("empty")).errorCode());
    assertEquals(0,history.statistics(1,"a").failedMessages(),"No QQ send was attempted");
    doThrow(new ApiException(502,"BOT_SEND_FAILED","do-not-log")).when(qq).send("a",1,"group","group1","GROUP_AT_MESSAGE_CREATE","group-msg","ok");
    bots.acceptOfficial("a",1,"GROUP_AT_MESSAGE_CREATE",json.readTree("""
        {"id":"group-msg","content":"hey","timestamp":"%s","group_openid":"group1","author":{"member_openid":"member","username":"昵称"}}
        """.formatted(Instant.now())));
    var group=history.detail(1,terminal("group-msg"));
    assertEquals("BOT_SEND_FAILED",group.errorCode()); assertEquals("昵称",group.senderDisplayName());
    assertEquals("ok",group.reply()); assertEquals(1,history.statistics(1,"a").failedMessages());
    assertEquals(0,history.statistics(1).todaySent());
    db.update("UPDATE studyflow_bots SET model_id=NULL WHERE id='a'");
    var defaultModel=models.available(1,"m");
    when(models.available(1,null)).thenThrow(ApiException.invalid("请先选择或配置默认聊天模型")).thenReturn(defaultModel);
    bots.acceptOfficial("a",1,"C2C_MESSAGE_CREATE",event("missing"));
    assertEquals("INVALID_REQUEST",history.detail(1,terminal("missing")).errorCode());
    bots.acceptOfficial("a",1,"C2C_MESSAGE_CREATE",event("inherited"));
    var inherited=history.detail(1,terminal("inherited"));
    assertEquals("success",inherited.status());assertEquals("m",inherited.modelId());
    assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM studyflow_bot_logs WHERE message LIKE '%do-not-log%'",Integer.class));
    insert("messages","stale","a",Instant.now().minusSeconds(610));
    db.update("UPDATE studyflow_bot_messages SET message_status='PROCESSING' WHERE id='stale'"); history.recover();
    assertEquals("PROCESSING_TIMEOUT",history.detail(1,"stale").errorCode());
  }
}
