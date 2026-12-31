package com.studyflow.ocr;

import static com.studyflow.ocr.OcrRepository.ACTIVE;
import static com.studyflow.ocr.OcrRepository.ts;
import static com.studyflow.ocr.OcrRecognition.*;
import static com.studyflow.model.enums.ModelProtocolEnum.OPENAI_CHAT_COMPLETIONS;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.studyflow.common.ApiException;
import com.studyflow.common.ImageDecoder;
import com.studyflow.model.client.UrlPolicy;
import com.studyflow.model.entity.AiModel;
import com.studyflow.model.entity.AiProvider;
import com.studyflow.model.enums.ModelCapabilityEnum;
import com.studyflow.model.router.ModelCatalog;
import com.studyflow.model.repository.ModelRepository;
import com.studyflow.model.router.ModelRequestRouter;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.Semaphore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class OcrService {
  static final int USER_ACTIVE=3, GLOBAL_ACTIVE=32, WORKERS=2;
  static final ZoneId BUSINESS_ZONE=ZoneId.of("Asia/Shanghai");
  static final String HISTORY=" WHERE user_id=? AND file_id IS NOT NULL ";
  record Submit(String fileId,String engineId,String mode,String language,List<String> options,String range,boolean consent,String revision,Double splitRatio) {}
  record Target(String id,String name,String model,String providerId,String providerName,String revision,int budget) {}
  record Test(String profile,String mode,String language,boolean consent,String revision) {}
  record Route(AiModel model,AiProvider provider,String revision) {}
  record Proof(Map<String,Set<String>> languages,Map<String,Map<String,String>> states,OcrRepository.Task latest) {}
  record Engine(String id,String modelId,String name,String type,boolean available,boolean thirdParty,
      Set<String> supportedModes,Set<String> supportedLanguages,Map<String,Set<String>> modeLanguages,
      List<String> options,String unavailableReason,String profile,Object latestTest,String providerName,String status,
      Map<String,Map<String,String>> verification,String revision,String latestTestReason) {}
  record Download(String name,String mime,byte[] content) {}

  private final OcrRepository repo;
  private final ModelRepository models;
  private final ModelRequestRouter router;
  private final UrlPolicy urls;
  private final ObjectMapper json;
  private final OcrRecognition recognition;
  private final TransactionTemplate tx;
  final LocalOcrClient local;
  private final Semaphore uploads=new Semaphore(2);
  final int maxBytes, attemptMs, totalMs, maxRetries;

  OcrService(OcrRepository repo,ModelRepository models,ModelRequestRouter router,UrlPolicy urls,ObjectMapper json,
      OcrRecognition recognition,TransactionTemplate tx,@Value("${studyflow.ocr.max-file-bytes:20971520}") int maxBytes,
      @Value("${studyflow.ocr.attempt-ms:120000}") int attemptMs,@Value("${studyflow.ocr.total-ms:180000}") int totalMs,
      @Value("${studyflow.ocr.max-retries:2}") int maxRetries,LocalOcrClient local) {
    this.local=local;
    this.repo=repo;this.models=models;this.router=router;this.urls=urls;this.json=json;this.recognition=recognition;this.tx=tx;
    this.maxBytes=Math.max(1024,Math.min(20*1024*1024,maxBytes));
    this.attemptMs=Math.max(1000,Math.min(180000,attemptMs));
    this.totalMs=Math.max(1000,Math.min(600000,totalMs));this.maxRetries=Math.max(0,Math.min(2,maxRetries));
  }

  Route route(long user,String id) {
    var model=models.model(user,id);
    return route(model,models.provider(user,model.providerId()));
  }

  private Route route(AiModel model,AiProvider provider) {
    if(!model.enabled()||!provider.enabled())throw new ApiException(409,"MODEL_DISABLED","模型或供应商已停用");
    if(!declaresOcr(model))throw new ApiException(422,"OCR_IMAGE_INPUT_REQUIRED","模型未声明 OCR 或图片输入能力");
    if(provider.baseUrl()==null||provider.baseUrl().isBlank()||model.modelId()==null||model.modelId().isBlank())
      throw new ApiException(409,"OCR_CONFIG_REQUIRED","请配置供应商 Base URL 和实际模型 ID");
    var routed=router.route(provider,model,OPENAI_CHAT_COMPLETIONS);
    if(provider.encryptedKey()==null || provider.encryptedKey().isBlank())
      throw new ApiException(409,"OCR_KEY_REQUIRED","请先配置供应商 API Key");
    urls.endpoint(routed.baseUrl(),routed.endpointOverride()==null?RESOURCE:routed.endpointOverride());
    // Include the effective route: database timestamps alone can repeat across updates.
    var snapshot=json.valueToTree(Arrays.asList("ocr-v2",model.id(),model.modelId(),model.displayName(),model.updatedAt().toString(),
        provider.id(),provider.updatedAt().toString(),provider.name(),routed.baseUrl(),routed.endpointOverride(),routed.timeoutMs(),
        new TreeMap<>(routed.defaultHeaders()),routed.requestSettings(),routed.encryptedKey()));
    var revision=UUID.nameUUIDFromBytes(snapshot.toString().getBytes(StandardCharsets.UTF_8)).toString();
    return new Route(model,routed,revision);
  }

  private static boolean declaresOcr(AiModel model) {
    return model.routing()!=null && model.routing().capabilities().stream().anyMatch(
        Set.of(ModelCapabilityEnum.OCR,ModelCapabilityEnum.VISION,ModelCapabilityEnum.IMAGE_INPUT)::contains);
  }

  private static String profile(AiModel model) { return ModelCatalog.deepSeekOcr(model.modelId())?DEEPSEEK:VISION; }

  private static Set<String> modes(String profile) {
    return DEEPSEEK.equals(profile)?Set.of("GENERAL","HANDWRITING","DOCUMENT"):
        EnumSet.allOf(Mode.class).stream().map(Mode::name).collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
  }

  private static void requireMode(String profile,String mode) {
    if(!modes(profile).contains(mode))
      throw new ApiException(422,"OCR_MODE_UNSUPPORTED","该引擎未接入此模式，请手动选择支持该模式的视觉模型");
  }

  private static String verification(OcrRepository.Task task) {
    if(task==null)return "UNVERIFIED";
    if(task.active())return "TESTING";
    if("OCR_IMAGE_UNSUPPORTED".equals(task.errorCode()))return "UNSUPPORTED";
    return "COMPLETED".equals(task.status())?"VERIFIED":"TEST_FAILED";
  }

  private Proof proof(long user,String id,String revision,String profile) {
    var rows=repo.tasks("""
        WHERE t.user_id=? AND t.engine_id=? AND t.revision=? AND t.file_id IS NULL
          AND t.prompt_profile=? AND t.task_status<>'CANCELED'
          AND NOT EXISTS (SELECT 1 FROM ocr_tasks p WHERE p.user_id=t.user_id AND p.engine_id=t.engine_id
            AND p.revision=t.revision AND p.file_id IS NULL AND p.task_status<>'CANCELED'
            AND p.prompt_profile=t.prompt_profile AND p.mode_name=t.mode_name AND p.language_code=t.language_code
            AND (p.created_at>t.created_at OR (p.created_at=t.created_at AND p.id>t.id)))
        ORDER BY t.created_at DESC,t.id DESC
        """,user,id,revision,profile);
    Map<String,Set<String>> languages=new LinkedHashMap<>();
    Map<String,Map<String,String>> states=new LinkedHashMap<>();
    for(String mode:LocalOcrClient.PROFILE.equals(profile)?LocalOcrClient.MODES:modes(profile)) {
      var byLanguage=new LinkedHashMap<String,String>();
      for(String language:languages(profile))byLanguage.put(language,"UNVERIFIED");
      states.put(mode,byLanguage);
    }
    for(var row:rows)if(states.containsKey(row.mode())&&states.get(row.mode()).containsKey(row.language())) {
      boolean passed="COMPLETED".equals(row.status());
      states.get(row.mode()).put(row.language(),verification(row));
      if(passed)languages.computeIfAbsent(row.mode(),k->new LinkedHashSet<>()).add(row.language());
    }
    var latest=rows.stream().filter(row->states.containsKey(row.mode())&&states.get(row.mode()).containsKey(row.language())).findFirst().orElse(null);
    return new Proof(languages,states,latest);
  }

  private static Set<String> languages(String profile) {
    if(LocalOcrClient.PROFILE.equals(profile))return Set.of("zh-en");
    return DEEPSEEK.equals(profile)?Set.of("auto"):new LinkedHashSet<>(LANGUAGES);
  }

  List<Engine> engines(long user) {
    var engines=new ArrayList<Engine>();
    var localProof=proof(user,LocalOcrClient.ID,local.revision,LocalOcrClient.PROFILE);
    engines.add(local.engine(localProof,verification(localProof.latest),localProof.latest==null?null:view(localProof.latest)));
    var providers=new HashMap<String,AiProvider>();
    for(var provider:models.providers(user))providers.put(provider.id(),provider);
    for(var model:models.models(user)) {
      var provider=providers.get(model.providerId());
      if(provider==null)continue;
      String profile=profile(model),type=DEEPSEEK.equals(profile)||model.routing()!=null &&
          model.routing().capabilities().contains(ModelCapabilityEnum.OCR)?"OCR":"VISION_MODEL";
      try {
        var route=route(model,provider);
        var proof=proof(user,model.id(),route.revision,profile);
        var latest=proof.latest;
        String status=verification(latest);
        engines.add(new Engine(model.id(),model.modelId(),model.displayName(),type,true,true,modes(profile),languages(profile),
            proof.languages,VISION.equals(profile)?OPTIONS:List.of(),null,profile,latest==null?null:view(latest),
            provider.name(),status,proof.states,route.revision,proof.latest==null?null:proof.latest.errorMessage()));
      } catch(ApiException e) {
        String status="MODEL_DISABLED".equals(e.code())?"DISABLED":e.status()==422?"UNSUPPORTED":"UNAVAILABLE";
        engines.add(new Engine(model.id(),model.modelId(),model.displayName(),type,false,true,
            Set.of(),Set.of(),Map.of(),List.of(),e.getMessage(),profile,null,provider.name(),status,Map.of(),null,null));
      }
    }
    return engines;
  }

  Object capabilities(long user) {
    var engines=engines(user);
    boolean available=engines.stream().anyMatch(Engine::available);
    var result=new LinkedHashMap<String,Object>();
    result.put("available",available);result.put("engines",engines);result.put("defaultEngineId",models.preferences(user).ocr());
    result.put("unavailableReason",available?null:engines.get(0).unavailableReason()+"，或在模型服务中配置支持图片输入的模型。");
    result.put("languages",List.of(Map.of("id","auto","name","自动识别"),Map.of("id","zh","name","简体中文"),Map.of("id","en","name","英语"),Map.of("id","zh-en","name","中英混合")));
    result.put("formats",List.of("image/jpeg","image/png","image/webp"));
    result.put("outputFormats",List.of("txt","md","json","latex","csv","html"));
    result.put("maxFileSize",maxBytes);result.put("maxPixels",16_000_000);result.put("maxBatchSize",10);result.put("maxConcurrency",USER_ACTIVE);
    result.put("regionRecognition",true);result.put("batchRecognition",true);
    result.put("cancellation",true);result.put("history",true);result.put("resultEditing",true);
    result.put("integrations",Map.of("notes",true,"knowledge",true,"ai",true));
    return result;
  }

  String upload(long user,String key,String filename,long length,InputStream input) throws IOException {
    String id=key(key);
    if(length>maxBytes)throw new ApiException(413,"OCR_FILE_TOO_LARGE","图片超过 OCR 上传大小限制");
    if(!uploads.tryAcquire())throw busy("图片校验繁忙，请稍后重试");
    try {
      byte[] content=input.readNBytes(maxBytes+1);
      if(content.length>maxBytes)throw new ApiException(413,"OCR_FILE_TOO_LARGE","图片超过 OCR 上传大小限制");
      var decoded=ImageDecoder.read(new ByteArrayInputStream(content));
      int width=decoded.image().getWidth(),height=decoded.image().getHeight();
      decoded.image().flush();
      if(Math.max(width,height)>16384)throw ApiException.invalid("图片单边不能超过 16384 像素");
      String name=filename(filename);
      return tx.execute(s->{
        repo.lock(user);
        if(repo.count("SELECT COUNT(*) FROM ocr_files WHERE id=? AND user_id=?",id,user)>0) {
          if(!Arrays.equals(content,repo.image(user,id).bytes()))throw conflict("上传标识已用于其他图片");
          return id;
        }
        if(repo.count("SELECT COUNT(*) FROM ocr_files WHERE id=?",id)>0)throw conflict("上传标识已被占用");
        long stored=repo.count("SELECT COALESCE(SUM(size_bytes),0) FROM ocr_files WHERE user_id=?",user);
        if(stored+content.length>200L*1024*1024)throw busy("OCR 图片存储额度已满，请清理历史图片");
        repo.insertImage(user,id,name,decoded.mime(),width,height,content,Instant.now());
        return id;
      });
    } finally { uploads.release(); }
  }

  private static String filename(String value) {
    String name=Objects.toString(value,"").replace('\\','/');
    name=name.substring(name.lastIndexOf('/')+1).replaceAll("[\\p{Cntrl}]","").strip();
    return name.isBlank()?"image":name.substring(0,Math.min(200,name.length()));
  }

  OcrRepository.Task create(long user,String requestKey,Submit body) {
    if(!body.consent)throw consent();
    String key=key(requestKey), mode=mode(body.mode), language=language(body.language), file=key(body.fileId),revision=key(body.revision);
    var opts=body.options==null?List.<String>of():body.options;
    boolean localEngine=LocalOcrClient.ID.equals(body.engineId);
    if(localEngine)local.validate(revision,mode,language,opts,body.splitRatio);
    else if(body.splitRatio!=null)throw ApiException.invalid("仅本地 OCR 支持分栏");
    if(opts.size()>OPTIONS.size() || !OPTIONS.containsAll(opts))throw ApiException.invalid("不支持的 OCR 高级选项");
    String options=json.valueToTree(new TreeSet<>(opts)).toString(), range=body.range;
    if(!"IMAGE".equals(range)&&!"CROP".equals(range))throw ApiException.invalid("不支持的识别区域");
    return tx.execute(s->{
      repo.lock(user);
      var existing=repo.byKey(user,key).orElse(null);
      if(existing!=null) {
        if(!Objects.equals(existing.fileId(),file)||!Objects.equals(existing.engineId(),body.engineId)
            ||!existing.mode().equals(mode)||!existing.language().equals(language)||!existing.options().equals(options)||!existing.revision().equals(revision)
            ||!Objects.equals(existing.splitRatio(),body.splitRatio)||!existing.range().equals(range)||existing.retryOf()!=null)throw conflict("提交标识已用于其他任务");
        return existing;
      }
      if(repo.count("SELECT COUNT(*) FROM ocr_files WHERE user_id=? AND id=?",user,file)==0)throw ApiException.missing();
      if(localEngine)return enqueue(user,key,file,null,localTarget(),LocalOcrClient.PROFILE,mode,language,options,range,body.splitRatio);
      var route=route(user,body.engineId);
      if(!route.revision.equals(revision))throw conflict("模型或供应商配置已更新，请刷新并重新确认发送目标");
      String profile=profile(route.model);
      requireMode(profile,mode);
      if(!VISION.equals(profile)&&(!opts.isEmpty()||!"auto".equals(language)))
        throw ApiException.invalid("该 OCR 引擎仅支持自动识别语言，不支持高级选项");
      return enqueue(user,key,file,null,remoteTarget(route,false),profile,mode,language,options,range,null);
    });
  }

  OcrRepository.Task probe(long user,String id,String requestKey,Test body) {
    if(!body.consent)throw consent();
    String key=key(requestKey),mode=mode(body.mode),language=language(body.language),profile=body.profile,revision=key(body.revision);
    boolean localEngine=LocalOcrClient.ID.equals(id);
    if(localEngine) {
      if(!LocalOcrClient.PROFILE.equals(profile))throw ApiException.invalid("请使用本地检测策略");
      local.validate(revision,mode,language,List.of(),null);
    } else if(!VISION.equals(profile)&&!DEEPSEEK.equals(profile))throw ApiException.invalid("请选择 OCR 提示策略");
    if(!languages(profile).contains(language))throw ApiException.invalid("该引擎不支持此检测语言");
    if("HANDWRITING".equals(mode))throw new ApiException(422,"OCR_HANDWRITING_UNVERIFIED","当前缺少可校验的真实手写测试图片，仍可在 OCR 工作台主动尝试识别");
    return tx.execute(s->{
      repo.lock(user);
      var existing=repo.byKey(user,key).orElse(null);
      if(existing!=null) {
        if(existing.fileId()!=null||!id.equals(existing.engineId())||!profile.equals(existing.profile())
            ||!mode.equals(existing.mode())||!language.equals(existing.language())||!revision.equals(existing.revision()))
          throw conflict("测试标识已用于其他任务");
        return existing;
      }
      Target target;
      if(localEngine)target=localTarget();
      else {
        var route=route(user,id);
        if(!route.revision.equals(revision))throw conflict("模型或供应商配置已更新，请刷新并重新确认发送目标");
        if(!profile(route.model).equals(profile))throw ApiException.invalid("请选择与实用识别一致的 OCR 策略");
        requireMode(profile,mode);
        target=remoteTarget(route,true);
      }
      if(repo.count("SELECT COUNT(*) FROM ocr_tasks WHERE user_id=? AND engine_id=? AND file_id IS NULL AND task_status IN ("+ACTIVE+")",user,id)>0)
        throw busy("该引擎正在进行 OCR 专项测试");
      return enqueue(user,key,null,null,target,profile,mode,language,"[]","IMAGE",null);
    });
  }

  OcrRepository.Task retry(long user,String id,String requestKey,boolean authorized) {
    if(!authorized)throw consent();
    String key=key(requestKey);
    return tx.execute(s->{
      repo.lock(user);
      var original=repo.task(user,id);
      if(original.fileId()==null||!"FAILED".equals(original.status()))throw conflict("只能重试失败的识别任务");
      var existing=repo.byKey(user,key).orElse(null);
      if(existing!=null) {
        if(!id.equals(existing.retryOf()))throw conflict("提交标识已用于其他任务");
        return existing;
      }
      if(repo.count("SELECT COUNT(*) FROM ocr_tasks WHERE user_id=? AND retry_of=? AND task_status IN ("+ACTIVE+")",user,id)>0)
        throw conflict("该识别记录已有重试任务");
      if(LocalOcrClient.PROFILE.equals(original.profile())) {
        local.validate(original.revision(),original.mode(),original.language(),List.of(),original.splitRatio());
        return enqueue(user,key,original.fileId(),id,localTarget(),original.profile(),original.mode(),original.language(),original.options(),original.range(),original.splitRatio());
      }
      var route=route(user,original.engineId());
      if(!route.revision.equals(original.revision())||!profile(route.model).equals(original.profile()))
        throw conflict("原供应商、模型或配置已变更，请重新上传图片并确认发送目标");
      requireMode(original.profile(),original.mode());
      return enqueue(user,key,original.fileId(),id,remoteTarget(route,false),original.profile(),original.mode(),original.language(),original.options(),original.range(),null);
    });
  }

  private Target localTarget() {
    return new Target(LocalOcrClient.ID,LocalOcrClient.NAME,LocalOcrClient.ID,"local",LocalOcrClient.PROVIDER,local.revision,totalMs);
  }
  private Target remoteTarget(Route route,boolean test) {
    return new Target(route.model.id(),route.model.displayName(),route.model.modelId(),route.provider.id(),route.provider.name(),
        route.revision,test?Math.min(totalMs,route.provider.requestSettings().testTotalTimeoutMs()):totalMs);
  }
  private OcrRepository.Task enqueue(long user,String key,String file,String retry,Target target,String profile,
      String mode,String language,String options,String range,Double splitRatio) {
    String active="SELECT COUNT(*) FROM ocr_tasks WHERE task_status IN ("+ACTIVE+") AND deadline_at>?";
    Instant now=Instant.now();
    if(repo.count(active+" AND user_id=?",ts(now),user)>=USER_ACTIVE||repo.count(active,ts(now))>=GLOBAL_ACTIVE)
      throw busy("OCR 队列已满，请等待其他任务完成");
    if(repo.count("SELECT COUNT(*) FROM ocr_tasks WHERE user_id=? AND created_at>=?",user,ts(now.minusSeconds(60)))>=12)
      throw busy("OCR 提交过于频繁，请稍后重试");
    String id=UUID.randomUUID().toString();
    repo.insert(new OcrRepository.Task(id,user,file,key,retry,target.id,target.name,target.model,
        target.providerId,target.providerName,target.revision,profile,mode,language,options,range,splitRatio,"PENDING",0,null,null,null,
        now,now,now.plusMillis(target.budget),
        null,null,0,0,0));
    return repo.task(user,id);
  }

  OcrRepository.Task task(long user,String id) { return repo.task(user,id); }
  OcrRepository.Image image(long user,String id) { return repo.image(user,id); }
  OcrRepository.Task cancel(long user,String id) {
    repo.task(user,id);
    repo.cancel(user,id,Instant.now());
    return repo.task(user,id);
  }

  Object history(long user,int page,int size,String keyword,String mode,String status,String date,String engineId) {
    if(page<1||page>10000||size<1||size>50)throw ApiException.invalid("OCR 分页参数超出范围");
    var where=new StringBuilder(" WHERE t.user_id=? AND t.file_id IS NOT NULL");
    var args=new ArrayList<Object>();args.add(user);
    if(keyword!=null&&!keyword.isBlank()) {
      if(keyword.length()>120)throw ApiException.invalid("搜索词过长");
      where.append(' ').append("""
          AND (LOWER(f.filename) LIKE ? ESCAPE '!' OR EXISTS (SELECT 1 FROM ocr_results r WHERE r.task_id=t.id
            AND (LOWER(r.original_output) LIKE ? ESCAPE '!' OR LOWER(r.edited_result) LIKE ? ESCAPE '!')))
          """);
      String pattern="%"+keyword.strip().toLowerCase(Locale.ROOT).replace("!","!!").replace("%","!%").replace("_","!_")+"%";
      Collections.addAll(args,pattern,pattern,pattern);
    }
    if(mode!=null&&!mode.isBlank()) { where.append(" AND t.mode_name=?");args.add(mode(mode)); }
    if(engineId!=null&&!engineId.isBlank()) {
      if(engineId.length()>64)throw ApiException.invalid("引擎标识过长");
      where.append(" AND t.engine_id=?");args.add(engineId);
    }
    if(status!=null&&!status.isBlank()) {
      if("QUEUED".equals(status))status="PENDING";
      if(!Set.of("PENDING","PROCESSING","RETRYING","FAILED","CANCELED","COMPLETED").contains(status))
        throw ApiException.invalid("不支持的任务状态");
      where.append(" AND t.task_status=?");args.add(status);
    }
    if(date!=null&&!date.isBlank()) {
      try {
        var day=LocalDate.parse(date);where.append(" AND t.created_at>=? AND t.created_at<?");
        args.add(ts(day.atStartOfDay(BUSINESS_ZONE).toInstant()));args.add(ts(day.plusDays(1).atStartOfDay(BUSINESS_ZONE).toInstant()));
      } catch(DateTimeException e) { throw ApiException.invalid("日期格式无效"); }
    }
    long total=repo.count("SELECT COUNT(*)"+OcrRepository.JOIN+where,args.toArray());
    args.add(size);args.add((page-1)*size);
    var items=repo.tasks(where+" ORDER BY t.created_at DESC,t.id DESC LIMIT ? OFFSET ?",args.toArray());
    return Map.of("items",items.stream().map(this::view).toList(),"total",total,"page",page,"pageSize",size);
  }

  record HistoryEngine(String id,String name) {}
  List<HistoryEngine> historyEngines(long user) {
    return repo.historyEngines(user);
  }

  Object statistics(long user) {
    return Map.of("total",repo.count("SELECT COUNT(*) FROM ocr_tasks"+HISTORY,user),
        "completed",repo.count("SELECT COUNT(DISTINCT file_id) FROM ocr_tasks"+HISTORY+" AND task_status='COMPLETED'",user),
        "failed",repo.count("SELECT COUNT(*) FROM ocr_tasks"+HISTORY+" AND task_status='FAILED'",user));
  }

  ObjectNode view(OcrRepository.Task t) {
    var out=json.createObjectNode().put("id",t.id()).put("fileId",t.fileId()).put("fileName",t.filename())
        .put("fileSize",t.size()).put("mode",t.mode()).put("language",t.language()).put("status",t.status())
        .put("engineId",t.engineId()).put("engineName",t.engineName()).put("modelId",t.modelName())
        .put("providerId",t.providerId()).put("providerName",t.providerName()).put("profile",t.profile())
        .put("attempts",t.attempts()).put("retryCount",Math.max(0,t.attempts()-1)).put("errorCode",t.errorCode())
        .put("errorMessage",t.errorMessage()).put("createdAt",display(t.createdAt()));
    if(t.fileId()!=null)out.put("imageWidth",t.width()).put("imageHeight",t.height());
    if(t.splitRatio()!=null)out.put("splitRatio",t.splitRatio());
    if(t.completedAt()!=null)out.put("completedAt",display(t.completedAt())).put("durationMs",Duration.between(t.createdAt(),t.completedAt()).toMillis());
    if(t.usage()!=null)out.set("usage",recognition.parseJson(t.usage()));
    return out;
  }

  ObjectNode result(long user,String id) {
    var t=repo.task(user,id);
    var r=repo.result(user,id);
    var out=recognition.parseJson(r.original());
    var original=out.deepCopy();
    if(r.edited()!=null)out.setAll(recognition.parseJson(r.edited()));
    out.set("originalResult",original);
    if(!out.has("imageWidth"))out.put("imageWidth",t.width()).put("imageHeight",t.height());
    return out.put("taskId",id).put("originalOutput",r.output()).put("version",r.version());
  }

  ObjectNode edit(long user,String id,ObjectNode body) {
    return tx.execute(s->{
      repo.lock(user);
      var r=repo.result(user,id);
      var version=body.path("version");
      if(!version.isIntegralNumber()||!version.canConvertToInt())throw ApiException.invalid("缺少 OCR 结果版本");
      var original=recognition.parseJson(r.original());
      var edited=r.edited()==null?json.createObjectNode():recognition.parseJson(r.edited());
      if(body.hasNonNull("editedText"))edited.put("editedText",string(body.path("editedText"),96_000));
      if(body.hasNonNull("latex")&&original.has("formulas"))edited.put("latex",string(body.path("latex"),64_000));
      for(var field:STRUCTURES)if(body.hasNonNull(field)&&original.has(field))edited.set(field,recognition.structure(field,body.path(field)));
      if(edited.toString().length()>200_000)throw ApiException.invalid("OCR 校对内容过长");
      if(!repo.editResult(id,version.intValue(),edited.toString()))throw conflict("校对内容已更新，请重新打开记录");
      return result(user,id);
    });
  }

  void remove(long user,String id,boolean deleteSource) {
    tx.executeWithoutResult(s->{
      repo.lock(user);
      var task=repo.task(user,id);
      if(task.fileId()==null)throw ApiException.missing();
      if(task.active())throw conflict("请先取消该 OCR 任务");
      if(repo.count("SELECT COUNT(*) FROM studyflow_notes WHERE user_id=? AND source_type='OCR' AND source_id=?",user,id)>0
          ||repo.count("SELECT COUNT(*) FROM knowledge_document WHERE user_id=? AND source_type='OCR' AND source_id=?",user,id)>0
          ||repo.count("SELECT COUNT(*) FROM ocr_tasks WHERE user_id=? AND retry_of=?",user,id)>0)
        throw new ApiException(409,"OCR_SOURCE_REFERENCED","此记录仍被学习笔记、知识库资料或重试任务引用；删除相关引用后再移除。");
      repo.removeTask(user,id,task.fileId(),deleteSource);
    });
  }

  Download export(long user,String id,String format) {
    var result=result(user,id);
    String text=result.path("editedText").asText(result.path("originalText").asText()),mime,output;
    switch(format) {
      case "txt" -> { mime="text/plain";output=text; }
      case "md" -> { mime="text/markdown";output=result.path("editedText").asText(result.path("markdown").asText(text)); }
      case "json" -> { mime="application/json";output=result.toPrettyString(); }
      case "latex" -> { mime="text/plain";output=result.path("latex").asText(""); }
      case "csv","html" -> {
        var data=new StringBuilder();
        boolean html=format.equals("html");
        if(html)data.append("<!doctype html><meta charset=\"utf-8\">");
        for(var table:result.path("tables")) {
          if(html)data.append("<table>");
          for(var row:table.path("rows")) {
            if(html)data.append("<tr>");
            int column=0;
            for(var cell:row) {
              String value=cell.path("text").asText();
              if(html)data.append("<td rowspan=\"").append(cell.path("rowSpan").asInt(1)).append("\" colspan=\"")
                  .append(cell.path("colSpan").asInt(1)).append("\">")
                  .append(org.springframework.web.util.HtmlUtils.htmlEscape(value)).append("</td>");
              else {
                if(column++>0)data.append(',');
                if(value.matches("(?s)^[\\s\\p{Cf}]*[=+@-].*")||value.startsWith("\t")||value.startsWith("\r")||value.startsWith("\n"))value="'"+value;
                data.append('"').append(value.replace("\"","\"\"")).append('"');
              }
            }
            data.append(html?"</tr>":"\r\n");
          }
          data.append(html?"</table>":"\r\n");
        }
        mime=html?"text/html":"text/csv";output=data.toString();
      }
      default -> throw ApiException.invalid("不支持的 OCR 导出格式");
    }
    return new Download("ocr-"+id+"."+("latex".equals(format)?"tex":format),mime+";charset=UTF-8",output.getBytes(StandardCharsets.UTF_8));
  }

  private static String display(Instant time) { return time.atZone(BUSINESS_ZONE).toOffsetDateTime().toString(); }
  private static String key(String value) {
    if(value==null||!value.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))
      throw ApiException.invalid("缺少有效的 UUID 标识");
    return value.toLowerCase(Locale.ROOT);
  }
  private static String mode(String value) {
    try { return Mode.valueOf(Objects.toString(value,"")).name(); }
    catch(IllegalArgumentException e) { throw ApiException.invalid("不支持的 OCR 模式"); }
  }
  private static String language(String value) {
    if(value==null||!LANGUAGES.contains(value))throw ApiException.invalid("不支持的 OCR 语言");
    return value;
  }
  private static ApiException conflict(String msg) { return new ApiException(409,"OCR_CONFLICT",msg); }
  private static ApiException busy(String msg) { return new ApiException(429,"OCR_LIMIT",msg); }
  private static ApiException consent() { return new ApiException(400,"OCR_CONSENT_REQUIRED","请确认将任务图片发送给所选模型供应商"); }
}
