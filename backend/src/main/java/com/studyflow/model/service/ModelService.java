package com.studyflow.model.service;

import com.studyflow.common.ApiException;
import com.studyflow.model.client.*;
import com.studyflow.model.adapter.RetrievalAdapter;
import com.studyflow.model.dto.ModelDtos.*;
import com.studyflow.model.dto.ModelPreferences;
import com.studyflow.model.entity.*;
import com.studyflow.model.repository.ModelRepository;
import com.studyflow.model.router.*;
import com.studyflow.model.enums.*;
import static com.studyflow.model.enums.ModelCapabilityEnum.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

@Service
public class ModelService {
  private final ModelRepository repo;
  private final SecretCipher cipher;
  private final UrlPolicy urls;
  private final ModelRequestRouter router;
  private final RetrievalAdapter retrieval;
  private final Semaphore tests=new Semaphore(3);
  private final org.springframework.transaction.support.TransactionTemplate transaction;
  public ModelService(ModelRepository repo,SecretCipher cipher,UrlPolicy urls,ModelRequestRouter router,
      org.springframework.transaction.support.TransactionTemplate transaction,RetrievalAdapter retrieval) {
    this.retrieval=retrieval;
    this.repo=repo;this.cipher=cipher;this.urls=urls;this.router=router;this.transaction=transaction;
  }
  public AiModelClient client(AiProvider p) { return router.chatClient(p.endpointType()); }
  public void stream(AiModel model,AiProvider provider,AiModelClient.ChatInput input,CallControl control,
                     java.util.function.Consumer<AiModelClient.Chunk> consumer) {
    if(!Boolean.FALSE.equals(model.supportsStreaming())) client(provider).streamChat(provider,input,control,consumer);
    else {
      var output=client(provider).chat(provider,input,control);
      output.checkComplete();
      consumer.accept(new AiModelClient.Chunk(output.content(),output.reasoning(),output.usage(),output.calls()));
      output.checkComplete();
    }
  }
  public List<ProviderView> providers(long user) { return repo.providers(user).stream().map(this::view).toList(); }
  private ProviderView view(AiProvider p) { return new ProviderView(p.id(),p.name(),p.providerType(),p.baseUrl(),p.endpointType(),p.enabled(),p.timeoutMs(),p.encryptedKey()!=null&&!p.encryptedKey().isBlank(),cipher.mask(p.encryptedKey()),p.createdAt(),p.updatedAt(),p.defaultHeaders(),p.requestSettings()); }
  @Transactional
  public ProviderView saveProvider(long user,String id,ProviderRequest r) {
    AiProvider old=id==null?null:repo.provider(user,id);
    urls.validate(r.baseUrl().trim());
    String protocol=r.endpointType()==null?(old==null?"openai-chat-completions":old.endpointType()):r.endpointType();
    ModelProtocolEnum.parse(protocol);
    Map<String,String> headers=r.defaultHeaders()!=null?r.defaultHeaders():old==null?Map.of():old.defaultHeaders();
    var settings=(r.requestSettings()!=null?r.requestSettings():old==null?AiProvider.RequestSettings.defaults():old.requestSettings()).validated();
    for(var h:headers.entrySet()) if(!Set.of("OpenAI-Organization","OpenAI-Project","X-Client-Name").contains(h.getKey()) || h.getValue()==null || !h.getValue().matches("[A-Za-z0-9 ._-]{1,128}"))
      throw ApiException.invalid("仅支持非敏感的组织、项目和客户端标识请求头");
    String key=id==null?UUID.randomUUID().toString():id;
    String encrypted=old==null?null:old.encryptedKey();
    if(r.apiKey()!=null&&!r.apiKey().isBlank()) {
      if(r.apiKey().chars().anyMatch(ch->ch<32||ch==127)) throw ApiException.invalid("密钥包含非法字符");
      encrypted=cipher.encrypt(r.apiKey().trim(),user+":"+key);
    }
    var p=new AiProvider(key,user,r.name().trim(),r.providerType()==null?"custom":r.providerType(),r.baseUrl().trim(),encrypted,protocol,r.enabled()==null?old==null||old.enabled():r.enabled(),r.timeoutMs()==null?old==null?30000:old.timeoutMs():r.timeoutMs(),Instant.now(),Instant.now(),headers,null,settings);
    repo.save(p,old==null);
    if(old!=null && (!Objects.equals(old.encryptedKey(),encrypted) || !old.baseUrl().equals(p.baseUrl()) || !old.defaultHeaders().equals(headers)
        || !old.endpointType().equals(protocol) || !Objects.equals(old.providerType(),p.providerType()) || old.enabled()!=p.enabled())) repo.clearTests(key);
    return view(repo.provider(user,key));
  }
  @Transactional public ProviderView status(long user,String id,boolean enabled) {
    var p=repo.provider(user,id);
    repo.save(new AiProvider(p.id(),p.userId(),p.name(),p.providerType(),p.baseUrl(),p.encryptedKey(),p.endpointType(),enabled,p.timeoutMs(),p.createdAt(),p.updatedAt(),p.defaultHeaders(),null,p.requestSettings()),false);
    if(enabled!=p.enabled())repo.clearTests(id);
    return view(repo.provider(user,id));
  }
  public void deleteProvider(long user,String id) { repo.deleteProvider(user,id); }
  public List<ModelView> models(long user) {
    String def=repo.defaultModel(user),image=repo.defaultImage(user);
    return repo.models(user).stream().map(m->new ModelView(m,m.id().equals(def),m.id().equals(image))).toList();
  }
  @Transactional public AiModel saveModel(long user,String id,ModelRequest r) {
    var provider=repo.provider(user,r.providerId());AiModel old=id==null?null:repo.model(user,id);
    if(old!=null&&!old.providerId().equals(r.providerId())) throw ApiException.invalid("模型不能移动到其他服务商");
    var type=ModelTypeEnum.valueOf(r.modelType().toUpperCase(Locale.ROOT));
    ModelRouting route=r.routing();
    if(route==null && old!=null && type.name().equals(old.modelType())) route=old.routing();
    if(route==null) {
      if(type==ModelTypeEnum.CHAT && ModelCatalog.infer(r.modelId())==ModelTypeEnum.IMAGE) type=ModelTypeEnum.IMAGE;
      route=ModelCatalog.legacy(type,provider.endpointType(),r.supportsStreaming(),r.supportsVision(),r.supportsTools(),r.supportsReasoning());
    }
    ModelRequestRouter.validate(route);
    var caps=route.capabilities(); boolean chat=route.chatProtocol()!=null;
    var m=new AiModel(id==null?UUID.randomUUID().toString():id,r.providerId(),r.modelId().trim(),r.displayName().trim(),type.name(),r.enabled()==null||r.enabled(),
        r.routing()!=null?Boolean.valueOf(caps.contains(STREAMING)):r.supportsStreaming(),route.vision()?Boolean.TRUE:null,
        caps.contains(TOOL_CALLING)?Boolean.TRUE:null,caps.contains(REASONING)?Boolean.TRUE:r.routing()==null?null:Boolean.FALSE,
        chat?r.contextWindow():null,chat?r.maxOutputTokens():null,chat?r.temperature():null,chat?r.topP():null,r.sortOrder()==null?0:r.sortOrder(),Instant.now(),Instant.now(),route,null,null,null,null);
    repo.save(m,old==null);
    if((!chat || !m.enabled()) && m.id().equals(repo.defaultModel(user))) repo.setDefault(user,null);
    boolean image=m.enabled() && (route.supports(ModelProtocolEnum.OPENAI_IMAGE_GENERATIONS) || route.supports(ModelProtocolEnum.OPENAI_IMAGE_EDITS));
    if(Boolean.TRUE.equals(r.defaultImage()) && !image) throw ApiException.invalid("默认图片模型必须启用并支持图片生成或编辑");
    if(r.defaultImage()!=null || old!=null && !image) repo.setDefaultImage(user,m.id(),image && Boolean.TRUE.equals(r.defaultImage()));
    return repo.model(user,m.id());
  }
  public void deleteModel(long user,String id) { repo.deleteModel(user,id); }
  public ModelPreferences preferences(long user){return repo.preferences(user);}
  @Transactional public ModelPreferences preferences(long user,ModelPreferences input){
    var enabled=repo.providers(user).stream().filter(AiProvider::enabled).map(AiProvider::id).toList();
    var candidates=repo.models(user).stream().filter(m->m.enabled()&&enabled.contains(m.providerId())).toList();
    var p=new ModelPreferences(choice(candidates,input.chat(),null),choice(candidates,input.vision(),VISION),
        choice(candidates,input.image(),IMAGE_GENERATION),choice(candidates,input.embedding(),EMBEDDING),
        choice(candidates,input.rerank(),RERANK),choice(candidates,input.asr(),SPEECH_TO_TEXT),choice(candidates,input.ocr(),VISION));
    repo.savePreferences(user,p);
    return repo.preferences(user);
  }
  private String choice(List<AiModel> candidates,String id,ModelCapabilityEnum capability){
    if(id==null||id.isBlank())return null;
    return candidates.stream().filter(m->m.id().equals(id)&&matches(m,capability,null)).findFirst().orElseThrow(
        ()->ApiException.invalid("所选模型不可用或不支持对应能力："+Objects.toString(capability,"CHAT"))).id();
  }
  @Transactional public void setDefault(long user,String id) { available(user,id);repo.setDefault(user,id); }
  public String defaultChatId(long user) { return repo.defaultModel(user); }
  public List<ModelView> availableModels(long user) { return availableModels(user,null,null); }
  public List<ModelView> availableModels(long user,ModelCapabilityEnum capability,ModelProtocolEnum protocol) {
    var enabled=repo.providers(user).stream().filter(AiProvider::enabled).map(AiProvider::id).toList();
    return models(user).stream().filter(v->v.config().enabled()&&enabled.contains(v.config().providerId())&&matches(v.config(),capability,protocol)).toList();
  }
  private boolean matches(AiModel m,ModelCapabilityEnum capability,ModelProtocolEnum protocol){
      var r=m.routing();
      if(capability!=null && !r.capabilities().contains(capability) && !(capability==VISION && r.vision())) return false;
      if(capability==null && protocol==null) return r.supports(r.chatProtocol());
      return r.supportedProtocols().stream().filter(r::supports).filter(p->protocol==null || protocol==p)
          .anyMatch(p->capability==null || switch(capability) {
            case IMAGE_GENERATION -> p==ModelProtocolEnum.OPENAI_IMAGE_GENERATIONS;
            case IMAGE_EDIT -> p==ModelProtocolEnum.OPENAI_IMAGE_EDITS;
            case IMAGE_OUTPUT -> p.image();
            case IMAGE_INPUT -> p.chat() || p==ModelProtocolEnum.OPENAI_IMAGE_EDITS;
            case TEXT_INPUT -> p.chat() || p.image();
            case VISION -> p.chat() && r.vision();
            case EMBEDDING -> p==ModelProtocolEnum.OPENAI_EMBEDDINGS;
            case RERANK -> p==ModelProtocolEnum.RERANK;
            case AUDIO_INPUT,SPEECH_TO_TEXT -> p==ModelProtocolEnum.OPENAI_AUDIO_TRANSCRIPTIONS;
            case TEXT_OUTPUT,STREAMING,TOOL_CALLING,REASONING,STRUCTURED_OUTPUT,OCR -> p.chat();
            default -> false;
          });
  }
  public AiModel available(long user,String id) {
    String target=id==null||id.isBlank()?repo.defaultModel(user):id;
    if(target==null) throw new ApiException(400,"DEFAULT_CHAT_MODEL_REQUIRED","请先选择或配置默认聊天模型");
    AiModel m=repo.model(user,target);chatProvider(user,m);return m;
  }
  public AiProvider chatProvider(long user,AiModel m) { return router.route(repo.provider(user,m.providerId()),m,m.routing().chatProtocol()); }
  public List<RemoteModel> remote(long user,String id,String keyword) {
    var p=repo.provider(user,id); requireEnabled(p);
    if(!tests.tryAcquire()) throw new ApiException(429,"TEST_LIMIT","模型测试或发现请求过多，请稍后重试");
    try { return router.chatClient("openai-chat-completions").listModels(p,new CallControl()).stream().filter(m->keyword==null||m.id().toLowerCase(Locale.ROOT).contains(keyword.toLowerCase(Locale.ROOT))).toList(); }
    finally { tests.release(); }
  }
  public List<ModelView> importModels(long user,ImportRequest r) {
    var discovered=new HashMap<String,RemoteModel>();
    remote(user,r.providerId(),null).forEach(item->discovered.put(item.id(),item));
    return transaction.execute(s->importDiscovered(user,r,discovered));
  }
  private List<ModelView> importDiscovered(long user,ImportRequest r,Map<String,RemoteModel> discovered) {
    var provider=repo.provider(user,r.providerId());
    Set<String> existing=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);repo.models(user).stream().filter(m->m.providerId().equals(r.providerId())).forEach(m->existing.add(m.modelId()));
    for(String raw:new LinkedHashSet<>(r.modelIds())) {
      String id=raw.trim(); if(!existing.add(id)) continue;
      var item=discovered.get(id);
      var type=item==null?ModelCatalog.infer(id):ModelTypeEnum.valueOf(item.modelType());
      var route=item==null?ModelCatalog.defaults(type,provider.endpointType()):item.routing();
      saveModel(user,null,new ModelRequest(r.providerId(),id,id,type.name(),true,null,null,null,null,null,null,null,null,0,route));
    }
    return models(user);
  }
  static boolean retryable(ApiException e) {
    return e instanceof UpstreamException u && !"INSUFFICIENT_QUOTA".equals(u.code()) &&
        (u.upstreamStatus()!=null && Set.of(408,429,500,502,503,504).contains(u.upstreamStatus())
            || Set.of("TIMEOUT","NETWORK_ERROR","DNS_FAILURE").contains(u.code()));
  }
  static long backoff(AiProvider.RequestSettings settings,int retries) {
    long delay=Math.min(settings.retryMaxDelayMs(),(long)settings.retryInitialDelayMs()*(1L<<Math.min(retries,10)));
    return (long)(delay*(0.8+ThreadLocalRandom.current().nextDouble()*0.4));
  }
  public TestResult test(long user,String providerId,String modelId) {
    var p=repo.provider(user,providerId);AiModel m=modelId==null?null:repo.model(user,modelId);
    var protocol=m==null?null:m.routing().defaultProtocol();
    boolean vector=protocol==ModelProtocolEnum.OPENAI_EMBEDDINGS || protocol==ModelProtocolEnum.RERANK;
    requireEnabled(p);
    if(m!=null) {
      if(!m.providerId().equals(p.id())) throw ApiException.missing();
      if(m.routing().defaultProtocol()!=null && m.routing().defaultProtocol().image()) throw ApiException.invalid("图片推理需单独确认费用后提交图片测试任务");
      if(!vector) {
        if(protocol==null || !protocol.chat()) throw ModelRequestRouter.unsupported();
        p=chatProvider(user,m);
      }
    }
    if(!tests.tryAcquire()) throw new ApiException(429,"TEST_LIMIT","同时最多执行三个模型测试");
    long start=System.nanoTime();TestResult result=null;
    var settings=p.requestSettings(); long totalDeadline=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(settings.testTotalTimeoutMs());
    int retries=0;
    try { while(true) try {
      var control=new CallControl();
      long remaining=TimeUnit.NANOSECONDS.toMillis(totalDeadline-System.nanoTime());
      if(remaining<=0) throw new UpstreamException(null,"TIMEOUT","模型测试超过总时限");
      var testProvider=p.route(p.endpointType(),Math.min(settings.testTimeoutMs(),(int)Math.max(1000,remaining)),p.endpointOverride());
      String message="最小推理请求成功";
      if(m==null) { router.chatClient("openai-chat-completions").testConnection(testProvider,control);message="模型列表接口可访问；不代表推理可用"; }
      else if(vector) {
        var target=retrieval.target(user,modelId,protocol);
        if(protocol==ModelProtocolEnum.OPENAI_EMBEDDINGS) message="向量维度："+retrieval.embed(target,List.of("StudyFlow"),control).get(0).length;
        else retrieval.rerank(target,"学习",List.of("学习笔记","天气"),control);
      } else {
        var input=new AiModelClient.ChatInput(m.modelId(),List.of(new AiModelClient.Turn("user","Reply with OK.")),
            null,null,0,List.of(),null,false);
        var output=client(p).chat(testProvider,input,control);
        output.checkComplete();
        if(output.content()==null || output.content().isBlank())
          throw new UpstreamException(control.httpStatus(),"EMPTY_MODEL_OUTPUT","模型接口已响应，但未返回有效文本");
      }
      result=new TestResult(true,control.httpStatus(),(System.nanoTime()-start)/1000000,m==null?null:m.modelId(),null,message,Instant.now(),m==null?"discovery":"inference");
      break;
    } catch(ApiException e) {
      if(retryable(e)&&retries<settings.testMaxRetries()&&System.nanoTime()<totalDeadline) {
        long backoff=backoff(settings,retries);
        long wait=Math.min(backoff,TimeUnit.NANOSECONDS.toMillis(totalDeadline-System.nanoTime())); retries++;
        try { Thread.sleep(Math.max(0,wait)); } catch(InterruptedException interrupted) { Thread.currentThread().interrupt(); e.addSuppressed(interrupted); }
        if(Thread.currentThread().isInterrupted()) { result=new TestResult(false,null,(System.nanoTime()-start)/1000000,m==null?null:m.modelId(),"INTERRUPTED","模型测试已中断",Instant.now(),m==null?"discovery":"inference"); break; }
        continue;
      }
      com.studyflow.logging.Events.warn("model","test_failed",e,"providerId",p.id());
      result=new TestResult(false,e instanceof UpstreamException u?u.upstreamStatus():null,(System.nanoTime()-start)/1000000,m==null?null:m.modelId(),e.code(),e.getMessage(),Instant.now(),m==null?"discovery":"inference"); break; }
    } finally { tests.release(); }
    repo.logTest(user,p.id(),m==null?null:m.id(),result);
    com.studyflow.logging.Events.info("model","test_finished","providerId",p.id(),"result",result.success(),"ms",result.latencyMs());return result;
  }
  public List<TestResult> batchTest(long user,List<String> ids) {
    List<AiModel> models=ids.stream().distinct().map(id->repo.model(user,id)).toList();
    // Sequential within a batch, global semaphore caps concurrent requests across batches/users.
    return models.stream().map(m->test(user,m.providerId(),m.id())).toList();
  }
  private void requireEnabled(AiProvider p) { if(!p.enabled()) throw new ApiException(409,"PROVIDER_DISABLED","服务商已停用"); }
}
