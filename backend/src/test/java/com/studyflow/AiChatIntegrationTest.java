package com.studyflow;

import com.fasterxml.jackson.databind.*;
import com.studyflow.chat.dto.ChatDtos.*;
import com.studyflow.chat.entity.ChatMessage;
import com.studyflow.chat.repository.ChatRepository;
import com.studyflow.chat.service.*;
import com.studyflow.common.ApiException;
import com.studyflow.model.client.*;
import com.studyflow.model.dto.ModelDtos.*;
import com.studyflow.model.entity.*;
import com.studyflow.model.service.*;
import com.sun.net.httpserver.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;
import org.springframework.http.MediaType;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.boot.test.web.client.TestRestTemplate;
import javax.crypto.KeyGenerator;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={"spring.datasource.url=jdbc:h2:mem:studyflowtest;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE", "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=", "spring.sql.init.mode=never", "spring.flyway.enabled=false"})
@AutoConfigureMockMvc
class AiChatIntegrationTest {
  static final HttpServer upstream;
  static final ObjectMapper JSON=new ObjectMapper();
  static volatile String scenario="ok";
  static final List<JsonNode> requests=new CopyOnWriteArrayList<>();
  static volatile CountDownLatch streaming=new CountDownLatch(1),disconnected=new CountDownLatch(1);
  static {
    try {
      upstream=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
      upstream.setExecutor(Executors.newCachedThreadPool(r->{Thread t=new Thread(r,"mock-upstream");t.setDaemon(true);return t;}));
      upstream.createContext("/v1/",AiChatIntegrationTest::respond);upstream.start();
    } catch(IOException e) { throw new ExceptionInInitializerError(e); }
  }
  @DynamicPropertySource static void config(DynamicPropertyRegistry p) {
    p.add("studyflow.ai.encryption-key",()->{try{var k=KeyGenerator.getInstance("AES");k.init(256);return Base64.getEncoder().encodeToString(k.generateKey().getEncoded());}catch(Exception e){throw new IllegalStateException(e);}});
  }
  static String origin() { return "http://127.0.0.1:"+upstream.getAddress().getPort(); }
  @Autowired JdbcTemplate jdbc;
  @Autowired MockMvc mvc;
  @Autowired TestRestTemplate rest;
  @Autowired ModelService models;
  @Autowired ChatService chats;
  @Autowired ChatRepository chatRepo;
  @Autowired SecretCipher cipher;
  @Autowired UrlPolicy urls;
  @Autowired ChatContextService contexts;
  String token;
  @BeforeEach void setup() throws Exception {
    // Rebuild the isolated H2 fixture, including constraints and the ID registry.
    jdbc.execute("DROP ALL OBJECTS");
    String ddl=Files.readString(Path.of("src/main/resources/schema-h2.sql"));
    for(String statement:ddl.split(";")) if(!statement.isBlank()) jdbc.execute(statement);
    jdbc.update("INSERT INTO studyflow_users(id,email,provider) VALUES (1,'one@example.test','email'),(2,'two@example.test','email')");
    jdbc.update("INSERT INTO studyflow_user_id_registry(user_id) VALUES (1),(2)");
    token=(UUID.randomUUID().toString()+UUID.randomUUID()).replace("-", "");
    jdbc.update("INSERT INTO studyflow_tokens(token,email,expires_at) VALUES (?,?,?)",token,"one@example.test",Timestamp.from(Instant.now().plusSeconds(3600)));
    scenario="ok";requests.clear();streaming=new CountDownLatch(1);disconnected=new CountDownLatch(1);
  }
  @AfterAll static void close() { upstream.stop(0); }
  ProviderView provider() { return models.saveProvider(1,null,new ProviderRequest("Test service","custom",origin()+"/v1","test-"+UUID.randomUUID(),"openai-chat-completions",true,5000)); }
  AiModel model(String provider) { return models.saveModel(1,null,new ModelRequest(provider,"fixture-chat","Fixture Chat","CHAT",true,true,null,null,null,16000,2048,0.5,0.9,0)); }
  CompletionRequest completion(String c,String m,String text) { return new CompletionRequest(c,m,text,null,null,null,128); }
  String conversation(String m) { return chats.create(1,new ConversationRequest(null,m,"You are a concise tutor",null)).id(); }
  static void respond(HttpExchange e) throws IOException {
    String mode=scenario;
    try {
      if(mode.startsWith("status")) { e.sendResponseHeaders(Integer.parseInt(mode.substring(6)),0);e.getResponseBody().write("upstream-secret-must-not-be-exposed".getBytes(StandardCharsets.UTF_8));return; }
      if(mode.equals("timeout")) { Thread.sleep(1600); }
      if(e.getRequestURI().getPath().endsWith("/models")) { send(e,"{\"data\":[{\"id\":\"fixture-chat\",\"owned_by\":\"fixture\"},{\"id\":\"fixture-chat\"},{\"id\":\"other-model\"}]}",false);return; }
      JsonNode request=JSON.readTree(e.getRequestBody());requests.add(request);
      boolean responses=e.getRequestURI().getPath().endsWith("responses");
      if(request.path("stream").asBoolean()) {
        e.getResponseHeaders().set("Content-Type","text/event-stream; charset=utf-8");e.sendResponseHeaders(200,0);
        var out=e.getResponseBody();
        if(mode.equals("blocking")) {
          out.write("data: {\"choices\":[{\"delta\":{\"content\":\"部分内容\"}}]}\n\n".getBytes(StandardCharsets.UTF_8));out.flush();streaming.countDown();
          for(int n=0;n<200;n++) {Thread.sleep(50);out.write(": heartbeat\n\n".getBytes(StandardCharsets.UTF_8));out.flush();}
          return;
        }
        String body=responses
            ?"event: response.output_text.delta\ndata: {\"type\":\"response.output_text.delta\",\"delta\":\"你好，世界\"}\n\nevent: response.reasoning_summary_text.delta\ndata: {\"type\":\"response.reasoning_summary_text.delta\",\"delta\":\"简短推理摘要\"}\n\nevent: response.completed\ndata: {\"type\":\"response.completed\",\"response\":{\"usage\":{\"input_tokens\":7,\"output_tokens\":3,\"total_tokens\":10}}}\n\n"
            :": heartbeat\r\ndata: {\"choices\":[{\"delta\":{\"content\":\"你好，\",\"reasoning_content\":\"hidden\"}}]}\r\n\r\ndata: {\"choices\":[{\"delta\":{\"content\":\"世界\\n```java\\nint x = 1;\\n```\"}}]}\n\ndata: {\"choices\":[],\"usage\":{\"prompt_tokens\":7,\"completion_tokens\":3,\"total_tokens\":10}}\n\n"+(mode.equals("partial")?"":"data: [DONE]\n\n");
        byte[] bytes=body.getBytes(StandardCharsets.UTF_8);for(int i=0;i<bytes.length;i+=3) {out.write(bytes,i,Math.min(3,bytes.length-i));out.flush();}
      } else send(e,responses?"{\"status\":\"completed\",\"output\":[{\"type\":\"message\",\"content\":[{\"type\":\"output_text\",\"text\":\"你好，世界\"}]}],\"usage\":{\"input_tokens\":7,\"output_tokens\":3,\"total_tokens\":10}}":"{\"choices\":[{\"message\":{\"content\":\"你好，世界\",\"reasoning_content\":\"hidden\"}}],\"usage\":{\"prompt_tokens\":7,\"completion_tokens\":3,\"total_tokens\":10}}",false);
    } catch(InterruptedException ex) {Thread.currentThread().interrupt();} catch(IOException ex) {disconnected.countDown();} finally {e.close();}
  }
  static void send(HttpExchange e,String text,boolean stream) throws IOException { byte[] bytes=text.getBytes(StandardCharsets.UTF_8);e.getResponseHeaders().set("Content-Type","application/json");e.sendResponseHeaders(200,bytes.length);e.getResponseBody().write(bytes); }

  @Test void providerCrudEncryptsRetainsAndNeverReturnsSecrets() throws Exception {
    var p=provider();String encrypted=jdbc.queryForObject("SELECT encrypted_key FROM ai_providers WHERE id=?",String.class,p.id());
    assertTrue(encrypted.startsWith("v1:"));String plain=cipher.decrypt(encrypted,"1:"+p.id());assertTrue(plain.startsWith("test-"));
    assertNotEquals(encrypted,cipher.encrypt(plain,"1:"+p.id()));
    assertThrows(ApiException.class,()->cipher.decrypt(encrypted,"2:"+p.id()));
    models.saveProvider(1,p.id(),new ProviderRequest("Renamed","custom",origin()+"/v1",null,"openai-chat-completions",true,4000));
    assertEquals(encrypted,jdbc.queryForObject("SELECT encrypted_key FROM ai_providers WHERE id=?",String.class,p.id()));
    var result=mvc.perform(get("/api/ai/providers").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    assertFalse(result.contains(plain));assertFalse(result.contains(encrypted));assertTrue(result.contains("maskedApiKey"));
    assertThrows(ApiException.class,()->models.status(2,p.id(),false));
    models.deleteProvider(1,p.id());assertTrue(models.providers(1).isEmpty());
  }
  @Test void remoteDiscoveryDeduplicatesAndImportPreservesLocalConfiguration() {
    var p=provider();var m=model(p.id());
    assertEquals(2,models.remote(1,p.id(),null).size());assertEquals(1,models.remote(1,p.id(),"other").size());
    models.importModels(1,new ImportRequest(p.id(),List.of("fixture-chat","other-model","other-model")));
    assertEquals(2,models.models(1).size());assertEquals("Fixture Chat",models.models(1).stream().map(ModelView::config).filter(v->v.id().equals(m.id())).findFirst().orElseThrow().displayName());
    assertNull(models.models(1).stream().map(ModelView::config).filter(v->v.modelId().equals("other-model")).findFirst().orElseThrow().supportsVision());
  }
  @Test void modelDefaultsDisabledProviderAndOwnershipAreEnforced() {
    var p=provider();var m=model(p.id());models.setDefault(1,m.id());assertTrue(models.availableModels(1).get(0).isDefault());
    assertThrows(ApiException.class,()->models.available(2,m.id()));
    models.status(1,p.id(),false);assertThrows(ApiException.class,()->models.available(1,m.id()));assertTrue(models.availableModels(1).isEmpty());
    models.deleteProvider(1,p.id());assertTrue(models.models(1).isEmpty());
  }
  @Test void connectionTestsClassifyAllHttpFailuresAndDoNotExposeUpstreamBody() {
    var p=provider();for(int code:new int[]{400,401,403,404,429,500,502,503}) {
      scenario="status"+code;var result=models.test(1,p.id(),null);assertFalse(result.success());assertEquals(code,result.httpStatus());assertEquals("UPSTREAM_HTTP_"+code,result.errorType());assertFalse(result.message().contains("upstream-secret"));
    }
    assertEquals(8,jdbc.queryForObject("SELECT COUNT(*) FROM ai_model_test_logs",Integer.class));
  }
  @Test void realHttpTimeoutIsReportedSpecifically() {
    var p=provider();models.saveProvider(1,p.id(),new ProviderRequest(p.name(),p.providerType(),p.baseUrl(),null,p.endpointType(),true,1000));
    scenario="timeout";assertEquals("TIMEOUT",models.test(1,p.id(),null).errorType());
  }
  @Test void urlPolicyAcceptsHttpTargetsWithoutResolvingDnsAndHandlesVersionedPrefixes() {
    assertEquals("http://8.8.8.8/v1",urls.validate("http://8.8.8.8/v1").toString());
    assertEquals("http://127.0.0.1:11434/v1",urls.validate("http://127.0.0.1:11434/v1").toString());
    assertEquals("http://169.254.169.254/latest",urls.validate("http://169.254.169.254/latest").toString());
    assertEquals("http://unresolved-host.invalid/v1",urls.validate("http://unresolved-host.invalid/v1").toString());
    assertThrows(ApiException.class,()->urls.validate("ftp://example.com/v1"));
    assertEquals(origin()+"/v1/chat/completions",urls.endpoint(origin()+"/v1/","chat/completions").toString());
    assertEquals(origin()+"/v1/models",urls.endpoint(origin(),"models").toString());
    assertEquals(origin()+"/api/paas/v4/models",urls.endpoint(origin()+"/api/paas/v4","models").toString());
    assertEquals(origin()+"/v1/responses",urls.endpoint(origin()+"/v1/chat/completions","responses").toString());
  }
  @Test void unauthenticatedExpiredAndOversizedRequestsAreBlocked() throws Exception {
    mvc.perform(get("/api/ai/models")).andExpect(status().isUnauthorized());
    mvc.perform(post("/api/chat/stream").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
    jdbc.update("UPDATE studyflow_tokens SET expires_at=?",Timestamp.from(Instant.now().minusSeconds(1)));
    mvc.perform(get("/api/chat/conversations").header("Authorization","Bearer "+token)).andExpect(status().isUnauthorized());
    jdbc.update("UPDATE studyflow_tokens SET expires_at=?",Timestamp.from(Instant.now().plusSeconds(3600)));
    mvc.perform(post("/api/chat/completions").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("x".repeat(270000))).andExpect(status().isPayloadTooLarge());
  }
  @Test void aiCorsSupportsAuthenticatedSsePreflightWithoutChangingAuthRoutes() throws Exception {
    mvc.perform(options("/api/chat/stream").header("Origin","http://localhost:5173").header("Access-Control-Request-Method","POST").header("Access-Control-Request-Headers","authorization,content-type"))
        .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin","http://localhost:5173"));
    mvc.perform(options("/api/auth/login").header("Origin","http://localhost:5173").header("Access-Control-Request-Method","POST"))
        .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin","http://localhost:5173"));
  }
  @Test void conversationCrudSearchAndUserIsolation() {
    var c=chats.create(1,new ConversationRequest("First lesson",null,null,null));
    chats.update(1,c.id(),new ConversationRequest("Algebra",null,null,true));assertTrue(chats.get(1,c.id()).pinned());
    assertEquals(1,chats.list(1,"algeb",1,10).total());assertEquals(0,chats.list(2,null,1,10).total());
    assertThrows(ApiException.class,()->chats.get(2,c.id()));assertThrows(ApiException.class,()->chats.delete(2,c.id()));
    chats.delete(1,c.id());assertEquals(0,chats.list(1,null,1,10).total());
  }
  @Test void expiredGenerationLeaseIsRecoveredAfterProcessRestart() {
    var p=provider();var m=model(p.id());String c=conversation(m.id());
    jdbc.update("UPDATE chat_conversations SET active_job_id='abandoned',active_since=? WHERE id=?",Timestamp.from(Instant.now().minusSeconds(300)),c);
    jdbc.update("INSERT INTO chat_messages(id,conversation_id,role,content,status) VALUES ('abandoned-reply',?,'assistant','','generating')",c);
    assertNull(chats.get(1,c).activeJobId());
    assertEquals("failed",jdbc.queryForObject("SELECT status FROM chat_messages WHERE id='abandoned-reply'",String.class));
  }
  @Test void persistedMultiTurnContextUsageAndHistoricalModelNameSurviveProviderDeletion() {
    var p=provider();var m=model(p.id());String c=conversation(m.id());
    var first=chats.complete(1,completion(c,m.id(),"Explain matrices"));assertEquals("completed",first.message().status());assertEquals(10,first.message().totalTokens());assertEquals("",first.message().reasoningContent());
    chats.complete(1,completion(c,m.id(),"Give an example"));
    JsonNode turns=requests.get(1).path("messages");assertEquals(4,turns.size());assertEquals("system",turns.get(0).path("role").asText());assertEquals("Explain matrices",turns.get(1).path("content").asText());
    assertEquals(4,chats.messages(1,c,1,100).total());
    models.deleteProvider(1,p.id());assertEquals("Fixture Chat",chats.messages(1,c,1,100).items().get(3).modelName());assertNull(chats.messages(1,c,1,100).items().get(3).modelConfigId());
  }
  @Test void streamedChineseMarkdownAndUsageArePersisted() throws Exception {
    var p=provider();var m=model(p.id());String c=conversation(m.id());
    MvcResult started=mvc.perform(post("/api/chat/stream").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(completion(c,m.id(),"Hello")))).andExpect(request().asyncStarted()).andReturn();
    started.getAsyncResult(8000);MvcResult ended=mvc.perform(asyncDispatch(started)).andExpect(status().isOk()).andReturn();
    String body=ended.getResponse().getContentAsString(StandardCharsets.UTF_8);assertTrue(body.contains("event:start"));assertTrue(body.contains("event:delta"));assertTrue(body.contains("event:usage"));assertTrue(body.contains("event:done"));assertFalse(body.contains("hidden"));
    ChatMessage reply=chats.messages(1,c,1,100).items().get(1);assertTrue(reply.content().contains("你好，世界"));assertTrue(reply.content().contains("```java"));assertEquals(10,reply.totalTokens());
  }
  @Test void truncatedUpstreamPreservesPartialTextAndFailedStatus() throws Exception {
    var p=provider();var m=model(p.id());String c=conversation(m.id());scenario="partial";
    chats.stream(1,completion(c,m.id(),"Hello"));awaitTerminal(c);
    ChatMessage reply=chats.messages(1,c,1,100).items().get(1);assertEquals("failed",reply.status());assertFalse(reply.content().isBlank());assertNotNull(reply.errorMessage());
  }
  @Test void stopCancelsActualUpstreamAndRejectsDuplicateAndForeignTask() throws Exception {
    var p=provider();var m=model(p.id());String c=conversation(m.id());scenario="blocking";
    chats.stream(1,completion(c,m.id(),"Long request"));assertTrue(streaming.await(5,TimeUnit.SECONDS));
    String job=chats.get(1,c).activeJobId();assertNotNull(job);
    assertThrows(ApiException.class,()->chats.stop(2,job));
    assertThrows(ApiException.class,()->chats.complete(1,completion(c,m.id(),"Duplicate")));
    chats.stop(1,job);awaitTerminal(c);assertTrue(disconnected.await(5,TimeUnit.SECONDS),"upstream socket must be closed");
    ChatMessage reply=chats.messages(1,c,1,100).items().get(1);assertEquals("stopped",reply.status());assertEquals("部分内容",reply.content());assertNull(chats.get(1,c).activeJobId());
  }
  @Test void regenerationAndEditFollowOnlyActiveBranch() throws Exception {
    var p=provider();var m=model(p.id());String c=conversation(m.id());
    chats.complete(1,completion(c,m.id(),"Original question"));String userId=chats.messages(1,c,1,100).items().get(0).id();
    chats.regenerate(1,new RegenerateRequest(c,m.id()));awaitTerminal(c);
    assertEquals(2,requests.get(1).path("messages").size(),"old assistant is excluded");assertEquals(2,chats.messages(1,c,1,100).total());
    chats.edit(1,userId,new EditRequest("Revised question",m.id()));awaitTerminal(c);
    var branch=chats.messages(1,c,1,100);assertEquals(2,branch.total());assertEquals("Revised question",branch.items().get(0).content());
    assertEquals("Revised question",requests.get(2).path("messages").get(1).path("content").asText());
    assertEquals(5,jdbc.queryForObject("SELECT COUNT(*) FROM chat_messages WHERE conversation_id=?",Integer.class,c));
  }
  @Test void responsesAdapterUsesDistinctPayloadAndSummaryEvents() throws Exception {
    var p=provider();models.saveProvider(1,p.id(),new ProviderRequest(p.name(),p.providerType(),p.baseUrl(),null,"openai-responses",true,5000));
    var m=model(p.id());String c=conversation(m.id());chats.stream(1,completion(c,m.id(),"Hello responses"));awaitTerminal(c);
    assertTrue(requests.get(0).has("input"));assertFalse(requests.get(0).has("messages"));assertTrue(requests.get(0).has("max_output_tokens"));
    var reply=chats.messages(1,c,1,100).items().get(1);assertEquals("completed",reply.status());assertEquals("简短推理摘要",reply.reasoningContent());assertEquals(10,reply.totalTokens());
  }
  @Test void contextBudgetKeepsLatestAndSystemButRejectsOversizedLatest() {
    Instant at=Instant.now();
    var user=new ChatMessage("u","c",null,"user","Old "+"a".repeat(1000),null,null,null,"completed",null,null,null,null,at,at);
    var assistant=new ChatMessage("a","c","u","assistant","reply",null,null,null,"completed",null,null,null,null,at,at);
    var latest=new ChatMessage("u2","c","a","user","Newest question",null,null,null,"completed",null,null,null,null,at,at);
    var context=contexts.build("System",List.of(user,assistant,latest),512,128);assertEquals(2,context.size());assertEquals("Newest question",context.get(1).content());
    assertThrows(ApiException.class,()->contexts.build("System",List.of(user),512,128));
  }
  @Test void completeHttpWorkflowThroughEmbeddedTomcatAndRealMockUpstream() throws Exception {
    var headers=new HttpHeaders();headers.setBearerAuth(token);headers.setContentType(MediaType.APPLICATION_JSON);
    var provider=rest.postForEntity("/api/ai/providers",new HttpEntity<>(new ProviderRequest("HTTP fixture","custom",origin()+"/v1","fixture-"+UUID.randomUUID(),"openai-chat-completions",true,5000),headers),JsonNode.class);
    assertEquals(200,provider.getStatusCode().value());String providerId=Objects.requireNonNull(provider.getBody()).path("data").path("id").asText();assertFalse(providerId.isEmpty());
    var model=rest.postForEntity("/api/ai/models",new HttpEntity<>(new ModelRequest(providerId,"fixture-chat","HTTP Model","CHAT",true,true,null,null,null,16000,2048,null,null,0),headers),JsonNode.class);
    assertEquals(200,model.getStatusCode().value());String modelId=Objects.requireNonNull(model.getBody()).path("data").path("id").asText();
    var conversation=rest.postForEntity("/api/chat/conversations",new HttpEntity<>(new ConversationRequest(null,modelId,null,null),headers),JsonNode.class);
    assertEquals(200,conversation.getStatusCode().value());String conversationId=Objects.requireNonNull(conversation.getBody()).path("data").path("id").asText();
    var first=rest.postForEntity("/api/chat/completions",new HttpEntity<>(completion(conversationId,modelId,"First turn"),headers),JsonNode.class);
    assertEquals(200,first.getStatusCode().value());assertEquals("completed",Objects.requireNonNull(first.getBody()).path("data").path("message").path("status").asText());
    var stream=rest.postForEntity("/api/chat/stream",new HttpEntity<>(completion(conversationId,modelId,"Second turn"),headers),String.class);
    assertEquals(200,stream.getStatusCode().value());assertTrue(Objects.requireNonNull(stream.getBody()).contains("event:done"));
    assertEquals(4,chats.messages(1,conversationId,1,100).total());assertEquals(3,requests.get(1).path("messages").size());
  }
  private void awaitTerminal(String conversation) throws InterruptedException {
    long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(8);
    while(chats.get(1,conversation).activeJobId()!=null&&System.nanoTime()<deadline) Thread.sleep(20);
    assertNull(chats.get(1,conversation).activeJobId(),"generation should finish within deadline");
  }
}
