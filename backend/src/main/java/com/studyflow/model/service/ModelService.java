package com.studyflow.model.service;

import com.studyflow.common.ApiException;
import com.studyflow.model.client.*;
import com.studyflow.model.dto.ModelDtos.*;
import com.studyflow.model.entity.*;
import com.studyflow.model.repository.ModelRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.Semaphore;

@Service
public class ModelService {
  private final ModelRepository repo;
  private final SecretCipher cipher;
  private final UrlPolicy urls;
  private final List<AiModelClient> clients;
  private final Semaphore tests=new Semaphore(3);
  public ModelService(ModelRepository repo,SecretCipher cipher,UrlPolicy urls,List<AiModelClient> clients) { this.repo=repo;this.cipher=cipher;this.urls=urls;this.clients=clients; }
  public AiModelClient client(AiProvider p) { return clients.stream().filter(c->c.supports(p.endpointType())).findFirst().orElseThrow(()->new ApiException(422,"PROTOCOL_NOT_SUPPORTED","该协议适配器尚未接入，请使用 OpenAI Compatible 或 Responses")); }
  public List<ProviderView> providers(long user) { return repo.providers(user).stream().map(this::view).toList(); }
  private ProviderView view(AiProvider p) { return new ProviderView(p.id(),p.name(),p.providerType(),p.baseUrl(),p.endpointType(),p.enabled(),p.timeoutMs(),p.encryptedKey()!=null&&!p.encryptedKey().isBlank(),cipher.mask(p.encryptedKey()),p.createdAt(),p.updatedAt()); }
  public ProviderView saveProvider(long user,String id,ProviderRequest r) {
    AiProvider old=id==null?null:repo.provider(user,id);
    urls.validate(r.baseUrl().trim());
    String protocol=r.endpointType()==null?"openai-chat-completions":r.endpointType();
    if(!Set.of("openai-chat-completions","openai-responses","anthropic-messages","google-gemini").contains(protocol)) throw ApiException.invalid("未知接口协议");
    String key=id==null?UUID.randomUUID().toString():id;
    String encrypted=old==null?null:old.encryptedKey();
    if(r.apiKey()!=null&&!r.apiKey().isBlank()) {
      if(r.apiKey().chars().anyMatch(ch->ch<32||ch==127)) throw ApiException.invalid("密钥包含非法字符");
      encrypted=cipher.encrypt(r.apiKey().trim(),user+":"+key);
    }
    var p=new AiProvider(key,user,r.name().trim(),r.providerType()==null?"custom":r.providerType(),r.baseUrl().trim(),encrypted,protocol,r.enabled()==null?old==null||old.enabled():r.enabled(),r.timeoutMs()==null?old==null?30000:old.timeoutMs():r.timeoutMs(),Instant.now(),Instant.now());
    repo.save(p,old==null);return view(repo.provider(user,key));
  }
  public ProviderView status(long user,String id,boolean enabled) { var p=repo.provider(user,id);repo.save(new AiProvider(p.id(),p.userId(),p.name(),p.providerType(),p.baseUrl(),p.encryptedKey(),p.endpointType(),enabled,p.timeoutMs(),p.createdAt(),p.updatedAt()),false);return view(repo.provider(user,id)); }
  public void deleteProvider(long user,String id) { repo.deleteProvider(user,id); }
  public List<ModelView> models(long user) { String def=repo.defaultModel(user);return repo.models(user).stream().map(m->new ModelView(m,m.id().equals(def))).toList(); }
  public AiModel saveModel(long user,String id,ModelRequest r) {
    repo.provider(user,r.providerId());AiModel old=id==null?null:repo.model(user,id);
    if(old!=null&&!old.providerId().equals(r.providerId())) throw ApiException.invalid("模型不能移动到其他服务商");
    String type=r.modelType().toUpperCase(Locale.ROOT);
    if(!Set.of("CHAT","EMBEDDING","RERANK","IMAGE","AUDIO","VISION","OCR","ASR","TTS").contains(type)) throw ApiException.invalid("未知模型类型");
    var m=new AiModel(id==null?UUID.randomUUID().toString():id,r.providerId(),r.modelId().trim(),r.displayName().trim(),type,r.enabled()==null||r.enabled(),r.supportsStreaming(),r.supportsVision(),r.supportsTools(),r.supportsReasoning(),r.contextWindow(),r.maxOutputTokens(),r.temperature(),r.topP(),r.sortOrder()==null?0:r.sortOrder(),Instant.now(),Instant.now());
    repo.save(m,old==null);return repo.model(user,m.id());
  }
  public void deleteModel(long user,String id) { repo.deleteModel(user,id); }
  @Transactional public void setDefault(long user,String id) { available(user,id);repo.setDefault(user,id); }
  public List<ModelView> availableModels(long user) { Set<String> enabled=new HashSet<>();repo.providers(user).stream().filter(AiProvider::enabled).forEach(p->enabled.add(p.id()));return models(user).stream().filter(v->v.config().enabled()&&v.config().modelType().equals("CHAT")&&enabled.contains(v.config().providerId())).toList(); }
  public AiModel available(long user,String id) {
    String target=id==null?repo.defaultModel(user):id;
    if(target==null) throw ApiException.invalid("请先选择或配置默认聊天模型");
    AiModel m=repo.model(user,target);AiProvider p=repo.provider(user,m.providerId());
    if(!m.enabled()||!p.enabled()) throw new ApiException(409,"MODEL_DISABLED","模型或服务商已停用");
    if(!"CHAT".equals(m.modelType())) throw ApiException.invalid("当前接口仅支持 CHAT 文本模型");
    client(p);return m;
  }
  public AiProvider provider(long user,String id) { return repo.provider(user,id); }
  public List<RemoteModel> remote(long user,String id,String keyword) {
    var p=repo.provider(user,id); requireEnabled(p);
    if(!tests.tryAcquire()) throw new ApiException(429,"TEST_LIMIT","模型测试或发现请求过多，请稍后重试");
    try { return client(p).listModels(p,new CallControl()).stream().filter(m->keyword==null||m.id().toLowerCase(Locale.ROOT).contains(keyword.toLowerCase(Locale.ROOT))).toList(); }
    finally { tests.release(); }
  }
  @Transactional public List<ModelView> importModels(long user,ImportRequest r) {
    repo.provider(user,r.providerId());
    Set<String> existing=new HashSet<>();repo.models(user).stream().filter(m->m.providerId().equals(r.providerId())).forEach(m->existing.add(m.modelId()));
    for(String id:new LinkedHashSet<>(r.modelIds())) if(existing.add(id.trim())) saveModel(user,null,new ModelRequest(r.providerId(),id.trim(),id.trim(),"CHAT",true,null,null,null,null,null,null,null,null,0));
    return models(user);
  }
  public TestResult test(long user,String providerId,String modelId) {
    var p=repo.provider(user,providerId);AiModel m=modelId==null?null:repo.model(user,modelId);
    requireEnabled(p);if(m!=null) available(user,m.id());
    if(!tests.tryAcquire()) throw new ApiException(429,"TEST_LIMIT","同时最多执行三个模型测试");
    long start=System.nanoTime();TestResult result;
    try {
      var c=client(p);var control=new CallControl();
      var testProvider=new AiProvider(p.id(),p.userId(),p.name(),p.providerType(),p.baseUrl(),p.encryptedKey(),p.endpointType(),p.enabled(),Math.min(p.timeoutMs(),10000),p.createdAt(),p.updatedAt());
      if(m==null)c.testConnection(testProvider,control);else c.testModel(testProvider,m.modelId(),control);
      result=new TestResult(true,control.httpStatus(),(System.nanoTime()-start)/1000000,m==null?null:m.modelId(),null,m==null?"模型列表接口可访问；不代表推理可用":"最小推理请求成功",Instant.now(),m==null?"discovery":"inference");
    } catch(ApiException e) { result=new TestResult(false,e instanceof UpstreamException u?u.upstreamStatus():null,(System.nanoTime()-start)/1000000,m==null?null:m.modelId(),e.code(),e.getMessage(),Instant.now(),m==null?"discovery":"inference"); }
    finally { tests.release(); }
    repo.logTest(user,p.id(),m==null?null:m.id(),result);return result;
  }
  public List<TestResult> batchTest(long user,List<String> ids) {
    List<AiModel> models=ids.stream().distinct().map(id->repo.model(user,id)).toList();
    // Sequential within a batch, global semaphore caps concurrent requests across batches/users.
    return models.stream().map(m->test(user,m.providerId(),m.id())).toList();
  }
  private void requireEnabled(AiProvider p) { if(!p.enabled()) throw new ApiException(409,"PROVIDER_DISABLED","服务商已停用"); }
}
