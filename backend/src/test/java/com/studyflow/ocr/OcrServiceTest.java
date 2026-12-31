package com.studyflow.ocr;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.common.ApiException;
import com.studyflow.model.client.AiHttpTransport;
import com.studyflow.model.client.CallControl;
import com.studyflow.model.client.UrlPolicy;
import com.studyflow.model.enums.ModelCapabilityEnum;
import com.studyflow.model.enums.ModelProtocolEnum;
import com.studyflow.model.repository.ModelRepository;
import com.studyflow.model.router.ModelCatalog;
import com.studyflow.model.router.ModelRequestRouter;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class OcrServiceTest {
  private static final String LOCAL="http://127.0.0.1:19999";
  private final ObjectMapper json=new ObjectMapper();
  private JdbcTemplate db;
  private OcrService service;

  @BeforeEach void setup() throws Exception {
    var source=new JdbcDataSource();
    source.setURL("jdbc:h2:mem:ocr_"+key()+";MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE");
    source.setUser("sa");
    db=new JdbcTemplate(source);
    for(String statement:Files.readString(Path.of("src/main/resources/schema-h2.sql")).split(";"))
      if(!statement.isBlank())db.execute(statement);
    db.update("INSERT INTO studyflow_users(id,email,provider) VALUES(1,'one@example.test','email'),(2,'two@example.test','email')");
    db.update("""
        INSERT INTO ai_providers(id,user_id,name,provider_type,base_url,encrypted_key,endpoint_type)
        VALUES('provider',1,'Local test','custom',?,'unused-test-value','openai-chat-completions')
        """,LOCAL);
    model("native","deepseek-ai/DeepSeek-OCR","OCR",true,null);
    model("vision","other-vision","VISION",true,null);
    service=new OcrService(new OcrRepository(db),new ModelRepository(db),new ModelRequestRouter(List.of(),List.of(),300000),
        new UrlPolicy(Set.of(LOCAL),Set.of()),json,new OcrRecognition(json,null),
        new TransactionTemplate(new DataSourceTransactionManager(source)),1024*1024,5000,10000,0,new LocalOcrClient(json,18765));
  }

  @Test void unverifiedEngineAcceptsOwnedImagesAndRetryWithoutChangingRoute() throws Exception {
    var engine=engine("native");
    assertTrue(engine.available());
    assertEquals("UNVERIFIED",engine.status());
    assertEquals(Set.of("auto"),engine.supportedLanguages());
    assertEquals(Set.of("GENERAL","HANDWRITING","DOCUMENT"),engine.supportedModes());
    String file=upload(),request=key();
    var body=submit(file,"native","GENERAL",engine.revision());
    var first=service.create(1,request,body);
    assertEquals(first.id(),service.create(1,request,body).id());
    assertEquals("PENDING",first.status());
    assertEquals(404,assertThrows(ApiException.class,()->service.create(2,key(),body)).status());
    assertEquals(404,assertThrows(ApiException.class,()->service.image(2,file)).status());
    assertEquals(404,assertThrows(ApiException.class,()->service.task(2,first.id())).status());
    db.update("UPDATE ocr_tasks SET task_status='FAILED' WHERE id=?",first.id());
    var retry=service.retry(1,first.id(),key(),true);
    assertEquals(first.id(),retry.retryOf());
    assertEquals(first.revision(),retry.revision());
    assertEquals("CANCELED",service.cancel(1,retry.id()).status());
    assertEquals("OCR_MODE_UNSUPPORTED",assertThrows(ApiException.class,
        ()->service.create(1,key(),submit(file,"native","FORMULA",engine.revision()))).code());
    assertEquals("UNVERIFIED",engine("native").status());
  }

  @Test void localSplitIsOwnedIdempotentAndSurvivesRetry() throws Exception {
    String file=upload(), request=key();
    var body=local(file,"HANDWRITING","zh-en",.51);
    var first=service.create(1,request,body);
    assertEquals("LOCAL",first.profile());
    assertEquals(first.id(),service.create(1,request,body).id());
    assertEquals(409,assertThrows(ApiException.class,()->service.create(1,request,local(file,"HANDWRITING","zh-en",.52))).status());
    assertEquals(404,assertThrows(ApiException.class,()->service.create(2,key(),body)).status());
    db.update("UPDATE ocr_tasks SET task_status='FAILED' WHERE id=?",first.id());
    assertEquals(404,assertThrows(ApiException.class,()->service.retry(2,first.id(),key(),true)).status());
    var retry=service.retry(1,first.id(),key(),true);
    assertEquals(.51,retry.splitRatio());
    assertEquals(first.id(),retry.retryOf());
    assertEquals("HANDWRITING",retry.mode());
    assertEquals("zh-en",retry.language());
  }

  @Test void splitAndEngineRestrictionsApplyBeforeQueueing() throws Exception {
    String file=upload();
    for(var body:List.of(local(file,"FORMULA","zh-en",null),local(file,"GENERAL","en",null),
        local(file,"GENERAL","zh-en",.049),local(file,"HANDWRITING","zh-en",.951),
        local(file,"GENERAL","zh-en",Double.NaN),
        new OcrService.Submit(file,"vision","GENERAL","auto",List.of(),"IMAGE",true,engine("vision").revision(),.5))) {
      assertEquals(400,assertThrows(ApiException.class,()->service.create(1,key(),body)).status());
    }
    assertEquals(0,history(1,null,null));
  }

  @Test void columnMigrationPreservesExistingTasksAndResults() throws Exception {
    var task=service.create(1,key(),submit(upload(),"native","GENERAL",engine("native").revision()));
    db.update("UPDATE ocr_tasks SET task_status='COMPLETED' WHERE id=?",task.id());
    db.update("INSERT INTO ocr_results(task_id,original_output,original_result) VALUES(?,?,?)",task.id(),"existing","{\"originalText\":\"existing\"}");
    // Reproduce the pre-V49 table in this test's isolated in-memory database.
    db.execute("ALTER TABLE ocr_tasks DROP COLUMN split_ratio");
    db.execute(Files.readString(Path.of("src/main/resources/db/migration/V49__ocr_column_split.sql")));
    assertNull(service.task(1,task.id()).splitRatio());
    assertEquals("existing",service.result(1,task.id()).path("originalText").asText());
  }

  private OcrService.Submit local(String file,String mode,String language,Double ratio) {
    return new OcrService.Submit(file,LocalOcrClient.ID,mode,language,List.of(),"IMAGE",true,service.local.revision,ratio);
  }

  @Test void proofIsScopedToModeLanguageAndRevisionAndDoesNotGateAttempts() throws Exception {
    var initial=engine("vision");
    var probe=new OcrService.Test("VISION","GENERAL","en",true,initial.revision());
    var task=service.probe(1,"vision",key(),probe);
    var recognition=new OcrRecognition(json,null);
    var sample=recognition.probe(task);
    String wrong="wrong fixture reply";
    assertEquals("OCR_PROBE_MISMATCH",assertThrows(ApiException.class,()->recognition.verify(OcrRecognition.Mode.GENERAL,
        sample,new OcrRecognition.Output(wrong,recognition.parse(task,wrong),json.createObjectNode()))).code());
    String expected=sample.line();
    recognition.verify(OcrRecognition.Mode.GENERAL,sample,
        new OcrRecognition.Output(expected,recognition.parse(task,expected),json.createObjectNode()));
    db.update("UPDATE ocr_tasks SET task_status='COMPLETED' WHERE id=?",task.id());
    var current=engine("vision");
    assertEquals("VERIFIED",current.verification().get("GENERAL").get("en"));
    assertEquals("UNVERIFIED",current.verification().get("GENERAL").get("zh"));
    assertEquals("UNVERIFIED",current.verification().get("FORMULA").get("en"));
    String file=upload();
    var previous=service.create(1,key(),submit(file,"vision","FORMULA",current.revision()));
    db.update("UPDATE ocr_tasks SET task_status='FAILED' WHERE id=?",previous.id());
    db.update("UPDATE ai_providers SET base_url=? WHERE id='provider'",LOCAL+"/other-path");
    assertEquals("UNVERIFIED",engine("vision").status());
    assertEquals(409,assertThrows(ApiException.class,()->service.probe(1,"vision",key(),probe)).status());
    assertEquals(409,assertThrows(ApiException.class,()->service.create(1,key(),submit(file,"vision","GENERAL",initial.revision()))).status());
    assertEquals(409,assertThrows(ApiException.class,()->service.retry(1,previous.id(),key(),true)).status());
    assertEquals(404,assertThrows(ApiException.class,()->service.probe(2,"vision",key(),probe)).status());
  }

  @Test void disabledUnconfiguredAndIncompatibleRoutesAreExplained() throws Exception {
    model("disabled","offline","OCR",false,null);
    model("text","text-model","CHAT",true,null);
    model("responses","responses-model","VISION",true,"""
        {"supportedProtocols":["OPENAI_RESPONSES"],"defaultProtocol":"OPENAI_RESPONSES",
         "capabilities":["VISION","TEXT_INPUT","TEXT_OUTPUT","IMAGE_INPUT"]}
        """);
    assertEquals("DISABLED",engine("disabled").status());
    assertEquals("UNSUPPORTED",engine("text").status());
    assertEquals("UNSUPPORTED",engine("responses").status());
    db.update("UPDATE ai_providers SET encrypted_key=NULL WHERE id='provider'");
    assertEquals("UNAVAILABLE",engine("native").status());
    db.update("UPDATE ai_providers SET encrypted_key='test',base_url='https://not-allowed.example.test' WHERE id='provider'");
    assertEquals("UNAVAILABLE",engine("native").status());
    assertEquals(List.of(LocalOcrClient.ID),service.engines(2).stream().map(OcrService.Engine::id).toList());
  }

  @Test void historySearchesOriginalAndEditedContentWithinTheOwnerAndEngine() throws Exception {
    var task=service.create(1,key(),submit(upload(),"native","GENERAL",engine("native").revision()));
    db.update("UPDATE ocr_tasks SET task_status='COMPLETED' WHERE id=?",task.id());
    db.update("INSERT INTO ocr_results(task_id,original_output,original_result) VALUES(?,?,?)",task.id(),"SF 64291","{\"originalText\":\"SF 64291\"}");
    var result=service.edit(1,task.id(),json.createObjectNode().put("version",service.result(1,task.id()).path("version").asInt())
        .put("editedText","Edited_100%"));
    assertEquals("SF 64291",result.path("originalResult").path("originalText").asText());
    assertEquals(1,history(1,"sf 64291","native"));
    assertEquals(1,history(1,"edited_100%","native"));
    assertEquals(0,history(1,"edited%","native"));
    assertEquals(0,history(1,"sf 64291","vision"));
    assertEquals(0,history(2,"sf 64291","native"));
    assertEquals(List.of(new OcrService.HistoryEngine("native","native")),service.historyEngines(1));
    assertTrue(service.historyEngines(2).isEmpty());
  }

  @Test void catalogDoesNotInferVisionFromAnIdAgainstExplicitTextCapabilities() throws Exception {
    var model=ModelCatalog.discover(json.readTree("""
        {"id":"deepseek-ai/DeepSeek-OCR","model_type":"CHAT","capabilities":["TEXT_INPUT","TEXT_OUTPUT"],
         "supported_protocols":["openai-responses"]}
        """),"openai-chat-completions");
    assertEquals("CHAT",model.modelType());
    assertFalse(model.routing().capabilities().contains(ModelCapabilityEnum.IMAGE_INPUT));
    assertEquals(Set.of(ModelProtocolEnum.OPENAI_RESPONSES),model.routing().supportedProtocols());
    var declared=ModelCatalog.discover(json.readTree("""
        {"id":"deepseek-ai/DeepSeek-OCR","capabilities":["IMAGE_INPUT","TEXT_OUTPUT"]}
        """),"openai-chat-completions");
    assertEquals("OCR",declared.modelType());
    assertEquals("UNKNOWN",ModelCatalog.discover(json.readTree("{\"id\":\"DeepSeek-OCR\"}"),null).modelType());
  }

  @Test void localProbeStatusIsScopedAndCancellationRestoresPriorEvidence() {
    var request=new OcrService.Test("LOCAL","GENERAL","zh-en",true,service.local.revision);
    String key=key();
    var task=service.probe(1,LocalOcrClient.ID,key,request);
    assertEquals(task.id(),service.probe(1,LocalOcrClient.ID,key,request).id());
    assertEquals("TESTING",engine(LocalOcrClient.ID).verification().get("GENERAL").get("zh-en"));
    assertEquals("UNVERIFIED",service.engines(2).get(0).verification().get("GENERAL").get("zh-en"));
    db.update("UPDATE ocr_tasks SET task_status='COMPLETED',created_at=DATEADD('SECOND',-2,created_at) WHERE id=?",task.id());
    var retry=service.probe(1,LocalOcrClient.ID,key(),request);
    service.cancel(1,retry.id());
    assertEquals("VERIFIED",engine(LocalOcrClient.ID).verification().get("GENERAL").get("zh-en"));
    assertEquals("UNVERIFIED",engine(LocalOcrClient.ID).verification().get("HANDWRITING").get("zh-en"));
    assertEquals(0,history(1,null,null));
    assertThrows(ApiException.class,()->service.probe(1,"native",key(),new OcrService.Test("DEEPSEEK","GENERAL","en",true,engine("native").revision())));
  }

  @Test void expiredUnusedUploadsAreCleanedWithoutRemovingReferencedImages() throws Exception {
    String unused=upload(), used=upload(), kept=upload();
    service.create(1,key(),local(used,"GENERAL","zh-en",null));
    db.update("UPDATE ocr_files SET created_at=DATEADD('DAY',-2,created_at),retained=(id=?)",kept);
    var repo=new OcrRepository(db);
    var cutoff=java.time.Instant.now().minusSeconds(86400);
    var stale=repo.staleFiles(cutoff);
    assertEquals(List.of(new OcrRepository.StaleFile(unused,1)),stale);
    repo.cleanUpload(stale.get(0),cutoff);
    assertThrows(ApiException.class,()->service.image(1,unused));
    assertNotNull(service.image(1,used));
    assertNotNull(service.image(1,kept));
  }

  @Test void outboundContractSendsOnlyOneImageAndNativePrompt() throws Exception {
    var route=service.route(1,"native");
    var task=service.create(1,key(),submit(upload(),"native","GENERAL",route.revision()));
    var image=service.image(1,task.fileId());
    var transport=new AiHttpTransport(null,null,json) {
      @Override public <T> T execute(com.studyflow.model.entity.AiProvider p,String resource,Object body,CallControl control,BodyHandler<T> handler) {
        var payload=json.valueToTree(body);
        assertEquals("/chat/completions",resource);
        assertEquals(3,payload.size());
        assertEquals("deepseek-ai/DeepSeek-OCR",payload.path("model").asText());
        assertEquals(false,payload.path("stream").booleanValue());
        assertEquals(1,payload.path("messages").size());
        var message=payload.path("messages").path(0);
        assertEquals("user",message.path("role").asText());
        assertEquals(2,message.path("content").size());
        assertEquals("data:image/png;base64,"+java.util.Base64.getEncoder().encodeToString(image.bytes()),
            message.path("content").path(0).path("image_url").path("url").asText());
        assertEquals("Free OCR.",message.path("content").path(1).path("text").asText());
        try (var stream=new ByteArrayInputStream("{\"choices\":[{\"message\":{\"content\":\"test only\"}}]}".getBytes(java.nio.charset.StandardCharsets.UTF_8))) {
          return handler.read(stream);
        } catch(Exception e) { throw new AssertionError(e); }
      }
    };
    var out=new OcrRecognition(json,transport).read(route.provider(),task,image,new CallControl());
    assertEquals("test only",out.result().path("originalText").asText());
    assertTrue(out.usage().isEmpty());
  }

  @Test void emptySpecializedResponsesAreNotSuccessfulRecognitions() throws Exception {
    var parser=new OcrRecognition(json,null);
    var file=upload();
    for(var entry:Map.of("FORMULA","formulas","TABLE","tables","QUESTION","questions").entrySet()) {
      var task=service.create(1,key(),submit(file,"vision",entry.getKey(),engine("vision").revision()));
      String empty="{\"text\":\"text only\",\""+entry.getValue()+"\":[]}";
      assertEquals("OCR_INVALID_OUTPUT",assertThrows(ApiException.class,()->parser.parse(task,empty)).code());
      if(entry.getKey().equals("TABLE"))assertThrows(ApiException.class,()->parser.parse(task,
          "{\"text\":\"\",\"tables\":[{\"headerRows\":0,\"rows\":[[]]}]}"));
      service.cancel(1,task.id());
    }
    var doc=service.create(1,key(),submit(file,"vision","DOCUMENT",engine("vision").revision()));
    assertThrows(ApiException.class,()->parser.parse(doc,"```markdown\n\n```"));
  }

  private static String key() { return UUID.randomUUID().toString(); }
  private String upload() throws Exception {
    var bitmap=new java.awt.image.BufferedImage(300,100,java.awt.image.BufferedImage.TYPE_INT_RGB);
    var graphics=bitmap.createGraphics();
    try { graphics.drawString("SF 64291",20,50); } finally { graphics.dispose(); }
    var output=new java.io.ByteArrayOutputStream();
    javax.imageio.ImageIO.write(bitmap,"png",output);
    byte[] bytes=output.toByteArray();
    return service.upload(1,key(),"known.png",bytes.length,new ByteArrayInputStream(bytes));
  }
  private OcrService.Engine engine(String id) {
    return service.engines(1).stream().filter(item->id.equals(item.id())).findFirst().orElseThrow();
  }
  private void model(String id,String remote,String type,boolean enabled,String routing) {
    db.update("INSERT INTO ai_models(id,provider_id,model_id,display_name,model_type,enabled,routing) VALUES(?,'provider',?,?,?,?,?)",
        id,remote,id,type,enabled,routing);
  }
  private static OcrService.Submit submit(String file,String engine,String mode,String revision) {
    return new OcrService.Submit(file,engine,mode,"auto",List.of(),"IMAGE",true,revision,null);
  }
  private int history(long user,String keyword,String engine) {
    return json.valueToTree(service.history(user,1,10,keyword,null,null,null,engine)).path("total").asInt();
  }
}
