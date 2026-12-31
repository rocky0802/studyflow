package com.studyflow.chat.router;

import com.studyflow.notification.event.*;

import com.studyflow.attachment.entity.Attachment;
import com.studyflow.attachment.service.AttachmentService;
import com.studyflow.chat.dto.DispatchRequest;
import com.studyflow.chat.repository.ChatRepository;
import com.studyflow.common.ApiException;
import com.studyflow.logging.Events;
import com.studyflow.model.dto.ImageGenerationRequestDTO;
import com.studyflow.model.repository.ModelRepository;
import com.studyflow.model.service.ImageService;
import com.studyflow.model.adapter.TranscriptionAdapter;
import com.studyflow.model.router.ModelRequestRouter;
import com.studyflow.model.vo.ImageGenerationResultVO;
import org.springframework.stereotype.Service;
import java.io.IOException;
import java.util.*;
import java.util.regex.Pattern;
import static com.studyflow.model.enums.ModelProtocolEnum.*;
import static com.studyflow.model.enums.ModelCapabilityEnum.*;

@Service
public class MultimodalRouter {
  @org.springframework.beans.factory.annotation.Autowired private org.springframework.context.ApplicationEventPublisher publisher;
  public record Decision(String action,ImageGenerationResultVO task) {}
  private static final Pattern QUESTION=Pattern.compile("什么|为何|为什么|怎么|如何|是否|吗[？?]?|分析|描述一下|解释|识别|解读|看懂|含义|总结|提取文字|[?？]$|\\b(what|why|how|describe|explain|analyze|read)\\b",Pattern.CASE_INSENSITIVE);
  private static final Pattern EDIT=Pattern.compile("改成|改为|修改|换成|替换|换个|去掉|移除|去除|优化|重绘|美化|调整|编辑|修图|抠图|变成|换背景|加上|添加|\\b(edit|replace|change|remove|modify|redraw)\\b",Pattern.CASE_INSENSITIVE);
  private static final Pattern DRAW=Pattern.compile("生成.{0,10}(图片|张|插图|海报|风景图)|画一|绘制|文生图|帮我画|\\b(draw|paint|generate an image)\\b",Pattern.CASE_INSENSITIVE);
  private static final Map<String,String> OPTIONS=Map.of("n","IMAGE_COUNT","size","IMAGE_SIZE","quality","IMAGE_QUALITY","output_format","IMAGE_FORMAT","background","IMAGE_BACKGROUND","response_format","IMAGE_RESPONSE_FORMAT","style","IMAGE_STYLE");
  private final AttachmentService attachments;
  private final ChatRepository chats;
  private final ModelRepository models;
  private final ImageService images;
  private final ModelRequestRouter router;
  private final TranscriptionAdapter audio;
  private final Set<String> activeAudio=java.util.concurrent.ConcurrentHashMap.newKeySet();
  public MultimodalRouter(AttachmentService attachments,ChatRepository chats,ModelRepository models,ImageService images,ModelRequestRouter router,TranscriptionAdapter audio) {
    this.router=router;this.audio=audio;
    this.attachments=attachments;this.chats=chats;this.models=models;this.images=images;
  }
  public String transcribe(long user,String id,String modelId) {
    var file=attachments.download(user,id);var info=file.info();
    if(!info.mime().startsWith("audio/") || !info.status().equals("AUDIO_PENDING")) throw ApiException.invalid("请添加尚未转录的音频");
    if(info.size()>25L*1024*1024) throw ApiException.invalid("转录接口单次最多 25 MB，请拆分音频");
    if(modelId==null||modelId.isBlank())modelId=models.preferences(user).asr();
    if(modelId==null)throw ApiException.invalid("请选择或配置默认转录模型");
    var model=models.model(user,modelId);
    var provider=router.route(models.provider(user,model.providerId()),model,OPENAI_AUDIO_TRANSCRIPTIONS);
    if(!activeAudio.add(info.id())) throw ApiException.invalid("正在转录，请勿重复提交");
    try {
      if(!attachments.get(user,id).status().equals("AUDIO_PENDING")) throw ApiException.invalid("该音频已处理");
      var ext=info.name().substring(info.name().lastIndexOf('.')+1).toLowerCase(Locale.ROOT);
      long started=System.nanoTime();
      Events.info("transcription","transcription_started","fileId",info.id(),"model",model.modelId());
      try {
        var text=audio.transcribe(provider,model.modelId(),file.path(),info.mime(),ext);
        attachments.transcript(user,id,text);
        Events.info("transcription","transcription_saved","fileId",info.id(),"ms",Events.ms(started));
        publisher.publishEvent(new Notice(user,NoticeKind.TRANSCRIBED,null,id));return text;
      } catch(RuntimeException failure) {
        Events.warn("transcription","transcription_failed",failure,"fileId",info.id(),"ms",Events.ms(started));
        publisher.publishEvent(new Notice(user,NoticeKind.TRANSCRIPTION_FAILED,null,id+":"+System.currentTimeMillis()/600000));throw failure;
      }
    } finally { activeAudio.remove(info.id()); }
  }
  public Decision dispatch(long user,DispatchRequest r) {
    var conversation=r.conversationId()==null ? null : chats.get(user,r.conversationId());
    if(conversation==null && !r.explicitMode()) throw ApiException.invalid("请选择会话");
    var model=models.model(user,r.modelConfigId());var route=model.routing();
    if(!model.enabled() || !models.provider(user,model.providerId()).enabled()) throw ApiException.invalid("模型或供应商已停用");
    var files=attachments.ready(user,r.attachmentIds());
    if(r.maskId()!=null) attachments.get(user,r.maskId());
    long count=files.stream().filter(Attachment::image).count();
    String text=r.content().trim();
    boolean ask=QUESTION.matcher(text).find();
    boolean modify=EDIT.matcher(text).find();
    boolean draw=DRAW.matcher(text).find();
    // Older clients rely on intent detection. An explicit toggle must never infer an unseen reference.
    boolean image=r.imageIntent() || !r.explicitMode() && (!route.supports(route.chatProtocol()) || !ask && (draw || modify && (count>0 || text.matches("(?s).*(背景|这张图|上一张|刚才的图).*"))));
    if(!r.explicitMode() && ask && image) {
      if(!route.supports(route.chatProtocol()) || count==0) throw ApiException.invalid("这看起来是提问，请选择对话模型并附上图片；如需改图，请明确描述修改要求");
      image=false;
    }
    if(!image) {
      if(!route.supports(route.chatProtocol())) throw ApiException.invalid("请选择支持文本对话的模型");
      if(r.maskId()!=null) throw ApiException.invalid("图片理解不使用遮罩，请移除遮罩");
      return new Decision("CHAT",null);
    }
    if(!r.imageIntent()) throw ApiException.invalid("如需生成或修改图片，请先选择图片模型并启用图片创作");
    if(r.explicitMode() && count!=files.size()) throw ApiException.invalid("图片创作只支持图片附件，请切回普通对话使用文档或音频");
    if(!r.explicitMode() && count==0 && !modify && !draw && !r.confirmReferences()) throw new ApiException(409,"CONFIRM_GENERATION","请确认是否要根据这段描述生成新图片");
    if(text.length()>8000) throw ApiException.invalid("图片描述不能超过 8000 字符");
    if(!r.explicitMode() && count>0 && !modify && !draw && !r.confirmReferences()) throw new ApiException(409,"CONFIRM_REFERENCES","请确认使用附件作为图片编辑参考图");
    if(count>1 && !r.confirmReferences()) throw new ApiException(409,"CONFIRM_REFERENCES","有多张图片，请确认全部作为参考图，或移除不需要的图片");
    for(var key:r.parameters().keySet()) {
      if(!OPTIONS.containsKey(key) || !route.defaultParameters().containsKey(key) && route.capabilities().stream().noneMatch(c->c.name().equals(OPTIONS.get(key))))
        throw ApiException.invalid("该模型未声明支持选定的图片参数");
    }
    if(r.maskId()!=null && !route.capabilities().contains(IMAGE_MASK)) throw ApiException.invalid("该模型未启用遮罩能力");
    var ids=new ArrayList<>(r.attachmentIds());String head=null;
    boolean previous=!r.explicitMode() && count==0 && modify && !draw;
    if(count>0 || previous || r.maskId()!=null) {
      if(!route.supports(OPENAI_IMAGE_EDITS)) throw ApiException.invalid("当前模型未配置图片编辑协议，请确认上游支持后在模型服务启用 images/edits");
      if(count==0 && !previous) throw ApiException.invalid("请添加需要编辑的参考图");
      if(previous) {
        head=conversation.headMessageId();
        if(head==null || !text.matches("(?is).*(上[一张轮]|刚才|背景|这张|这幅|这图|previous|background|this image).*")) throw ApiException.invalid("请添加要修改的图片，或点击历史图片的继续编辑");
        var last=chats.message(conversation.id(),head);
        if(!"assistant".equals(last.role()) || last.imageTaskId()==null) throw ApiException.invalid("上一轮没有生成图片，请添加参考图");
        var task=images.get(user,last.imageTaskId());
        if(task.images().size()!=1) throw ApiException.invalid("请在要使用的历史图片下点击继续编辑");
        var pic=task.images().get(0);
        if(attachments.linked(user,head).stream().anyMatch(a->a.id().equals(pic.id()))) ids.add(pic.id());
        else {
          try(var in=images.file(user,task.id(),pic.id()).resource().getInputStream()) {
            ids.add(attachments.upload(user,"上一张图片."+pic.mime().substring(6),in).id());
          } catch(IOException ex) { throw ApiException.invalid("历史图片读取失败，请重新添加",ex); }
        }
      }
    } else if(!route.supports(OPENAI_IMAGE_GENERATIONS)) throw ApiException.invalid("该模型不支持生成图片，请添加参考图或选择生成模型");
    var request=new ImageGenerationRequestDTO(model.id(),r.conversationId(),text,r.parameters(),false,false,r.explicitMode());
    return new Decision("IMAGE",images.submitAttached(user,request,ids,r.maskId(),head));
  }
}
