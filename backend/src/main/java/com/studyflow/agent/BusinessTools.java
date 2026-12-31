package com.studyflow.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.studyflow.attachment.service.AttachmentService;
import com.studyflow.bot.BotService;
import com.studyflow.chat.stream.GenerationTask;
import com.studyflow.common.ApiException;
import com.studyflow.recording.service.RecordingService;
import com.studyflow.common.BusinessTime;
import com.studyflow.knowledge.dto.KnowledgeRequests.*;
import com.studyflow.knowledge.service.*;
import com.studyflow.learning.*;
import com.studyflow.notes.NoteService;
import com.studyflow.notification.NotificationService;
import com.studyflow.workspace.dto.WorkspaceRequests.*;
import com.studyflow.workspace.service.*;
import org.springframework.stereotype.Component;
import java.time.*;
import java.util.*;
import java.util.regex.Pattern;
import static com.studyflow.agent.ToolRegistry.*;
import static com.studyflow.agent.ToolRegistry.Risk.*;

@Component
record BusinessTools(NoteService notes,KnowledgeService knowledge,RetrievalService retrieval,AttachmentService files,RecordingService recordings,
                     WorkspaceService workspace,LearningTodos todos,LearningPreferences preferences,LearningMemory memory,
                     NotificationService notifications,BotService bots,org.springframework.jdbc.core.JdbcTemplate db) {
  boolean canSendQq(GenerationTask t){return bots.list(t.userId).stream().anyMatch(bots::canSend);}
  static final Pattern QQ_SEND=Pattern.compile("(?i)^(?:请帮我|请|帮我)?(?:向|给|通过|用|使用|让)?\\s*QQ\\s*(?:Bot|机器人)\\s*"
      +"(?:(?<type>私聊|群聊|群号|QQ号)\\s*(?<target>[QB][0-9a-f]{12}|[1-9][0-9]{4,11})\\s*|(?<self>给我|向我|给本人)\\s*)?"
      +"发(?:送)?(?<toSelf>给我|给本人)?(?:一条消息|消息)?\\s*(?<separator>[：:]?)\\s*(?<body>.{1,2000})$");
  record QqChoice(Map<String,String> args,String prompt) {}
  QqChoice directQq(GenerationTask t){
    var match=QQ_SEND.matcher(Objects.toString(t.learningQuestion,"").strip());
    if(!match.matches())return null;
    String message=match.group("body").strip();
    if(match.group("separator").isEmpty())message=message.replaceFirst("的消息[。！!]?$","").strip();
    if(message.isEmpty())return new QqChoice(null,"请提供要发送的消息正文。");
    String type=Objects.toString(match.group("type"),"").startsWith("群")?"group":"private";
    String target=match.group("target");
    var active=bots.list(t.userId).stream().filter(bots::canSend).toList();
    if(active.isEmpty())return new QqChoice(null,"未发送。请先启动 QQ 机器人并开启私聊或群聊。");
    var choices=new ArrayList<Map<String,String>>();
    var mine=new ArrayList<Map<String,String>>();
    var labels=new ArrayList<String>();
    boolean oneBot=false,official=false;
    for(var bot:active){
      if(bot.protocol().equals("onebot11")){
        oneBot=true;
        if(target!=null&&target.matches("[0-9]+")&&(type.equals("group")?bot.groupChatEnabled():bot.privateChatEnabled()))
          choices.add(Map.of("botId",bot.id(),"chatType",type,"target",target,"message",message));
        continue;
      }
      official=true;
      for(var d:bots.destinations(t.userId,bot)){
        labels.add(bot.name()+" · "+d.label());
        var args=Map.of("botId",bot.id(),"chatType",d.chatType(),"target",d.target(),"message",message);
        if(target==null&&d.bound())mine.add(args);
        if(target!=null&&type.equals(d.chatType())&&target.equalsIgnoreCase(d.target()))choices.add(args);
      }
    }
    if(mine.size()==1)return new QqChoice(mine.get(0),null);
    String bind="请在「QQ Bot → 绑定我的 QQ」申请指令，用本人的 QQ 私聊运行中的官方机器人完成绑定，再重试。";
    if((match.group("self")!=null||match.group("toSelf")!=null)&&mine.isEmpty())return new QqChoice(null,"未发送。"+bind);
    if(target!=null&&choices.size()==1)return new QqChoice(choices.get(0),null);
    String prompt="未发送。请指定 QQ 消息的接收目标。";
    if(official&&mine.isEmpty()&&target==null)prompt+=bind;
    if(!labels.isEmpty())prompt+="请按「向QQ Bot 私聊或群聊 会话代号 发送：正文」指定会话：\n"+String.join("\n",labels);
    if(oneBot)prompt+="\nOneBot 请指定 QQ 号或群号，例如：向QQ Bot 群号 123456 发送：晚上好。若多个机器人匹配，请仅保留目标机器人运行。";
    return new QqChoice(null,prompt);
  }
  boolean enabled(GenerationTask t,String module){
    return !module.equals("memory")||preferences.get(t.userId).memoryConsent();
  }
  void register(ToolRegistry r){
    registerNotes(r);registerKnowledge(r);registerWorkspace(r);registerMedia(r);
    r.add("memory","get_memory_summary","读取已授权的长期记忆",READ,"",(t,a)->read(()->current(t.userId).summary(),"已读取记忆摘要"));
    r.add("memory","save_user_memory","提交本条消息中完整的学习事实原文，由系统提炼后确认保存",CHANGE,"content:500",(t,a)->{
      var old=current(t.userId);
      String fact=text(a,"content");
      if(!Objects.toString(t.learningQuestion,"").contains(fact))throw ApiException.invalid("请在本条消息中明确提供要保存的原文");
      return new Plan(Map.of("操作","保存长期记忆","内容",LearningMemory.preview(fact)),()->{
        memory.append(t.userId,old.version(),fact,t.conversationId,t.userMessageId);
        return new Result(true,"已保存到长期记忆，可在系统设置的学习偏好中查看。",null);
      });
    });
    for(String op:List.of("update","delete")){
      boolean delete=op.equals("delete");
      r.add("memory",op+"_user_memory",delete?"清空全部长期记忆":"替换完整记忆摘要",delete?DELETE:CHANGE,delete?"":"content:2000",(t,a)->{
        var old=current(t.userId);
        String next=text(a,"content");
        return new Plan(Map.of("操作",delete?"清空所有长期记忆":"更新后的完整摘要","内容",next),()->{
          current(t.userId);
          if(delete)memory.clear(t.userId,old.version());else memory.edit(t.userId,next,old.version());
          return new Result(true,delete?"已清空长期记忆":"已更新长期记忆",null);
        });
      });
    }
    r.add("notifications","list_notifications","查询近期通知",READ,"",(t,a)->read(()->notifications.events(t.userId).stream().limit(8).toList(),"已查询消息中心"));
    r.add("notifications","mark_notification_read","标记通知已读",CHANGE,"id",(t,a)->{
      String id=text(a,"id");var item=notifications.detail(t.userId,id);
      return new Plan(Map.of("通知",item.title(),"ID",id),()->{notifications.change(t.userId,NotificationService.Operation.READ,List.of(id));return saved(id,"通知已读");});
    });
    r.add("qq","get_qq_bot_status","查询机器人状态和主动发送能力",READ,"",(t,a)->read(()->bots.list(t.userId).stream().limit(10)
        .map(b->Map.of("id",b.id(),"name",b.name(),"status",b.status(),"protocol",b.protocol(),"canSend",bots.canSend(b),"destinations",bots.destinations(t.userId,b))).toList(),"已查询 QQ Bot 状态"));
    r.add("qq","send_qq_message","经确认发送纯文本。target 必须为本条消息指定的官方 QQ 会话代号或 OneBot QQ 号/群号，缺少时询问用户。",CHANGE,
        "botId chatType:private|group target:13 message:2000",(t,a)->{
      String id=text(a,"botId"),type=text(a,"chatType"),target=text(a,"target"),message=text(a,"message");
      var bot=bots.outbound(t.userId,id,type,target);
      var direct=directQq(t);
      if(direct!=null?!Map.of("botId",id,"chatType",type,"target",target,"message",message).equals(direct.args()):
          !Pattern.compile("(?<![a-zA-Z0-9])"+Pattern.quote(target)+"(?![a-zA-Z0-9])").matcher(Objects.toString(t.learningQuestion,"")).find())
        throw ApiException.invalid("请在本条消息中明确指定会话代号、QQ 号或群号");
      var label=bots.destinations(t.userId,bot).stream().filter(d->d.target().equals(target)&&d.chatType().equals(type))
          .map(BotService.Destination::label).findFirst().orElse(("group".equals(type)?"群聊 ":"私聊 ")+target);
      return new Plan(Map.of("机器人",bot.name(),"目标",label,"内容",message),()->{
        try{db.update("INSERT INTO agent_qq_dispatch(user_id,source_id,task_id) VALUES(?,?,?)",t.userId,t.userMessageId,t.id);}
        catch(org.springframework.dao.DuplicateKeyException e){throw ApiException.invalid("已阻止重复发送 QQ 消息，请先核实上次结果");}
        bots.sendConfirmed(t.userId,bot,type,target,message);
        return saved(id,(bot.protocol().equals("qq-official")?"QQ 官方接口":"OneBot")+" 已接受消息，未确认送达");
      });
    });
  }
  private LearningMemory.Memory current(long user){
    var state=memory.read(user);
    if(!state.enabled()||!preferences.get(user).memoryConsent())throw ApiException.invalid("长期记忆未启用");
    return state;
  }
  private void registerNotes(ToolRegistry r){
    r.add("notes","search_notes","按更新时间列出或搜索笔记，每页5条",READ,"keyword?:100 page?:int",(t,a)->read(()->{
      var page=notes.list(t.userId,"all",null,text(a,"keyword"),"updated",a.path("page").asInt(1),5,null);
      var rows=((List<?>)page.get("items")).stream().map(row->only((Map<?,?>)row,"id","title","updatedAt","summary")).toList();
      return Map.of("total",page.get("total"),"items",rows);
    },"已查询学习笔记"));
    r.add("notes","get_note","读取一篇笔记（长文截取）",READ,"id",(t,a)->new Plan(Map.of(),()->{
      var n=notes.get(t.userId,text(a,"id"));var data=only(n,"id","title","updatedAt");data.put("content",clip((String)n.get("content"),3000));
      return new Result(data,"已读取笔记",n.get("id").toString(),noteCard(t.userId,n));
    }));
    r.add("notes","search_note_tags","查询标签和文件夹 ID",READ,"",(t,a)->read(()->Map.of("tags",notes.tags(t.userId).stream().limit(20).toList(),"folders",notes.folders(t.userId).stream().limit(20).toList()),"已查询分类和标签"));
    r.add("notes","create_note","保存 Markdown 笔记，tags 是已有标签 ID",CREATE,"title:160 content:16000 folderId? tags?:array",(t,a)->{
      Map<String,Object> data=new LinkedHashMap<>();data.put("title",text(a,"title"));data.put("content",text(a,"content"));
      if(a.has("folderId"))data.put("folderId",text(a,"folderId"));if(a.has("tags"))data.put("tags",strings(a.get("tags")));
      return new Plan(Map.copyOf(data),()->{
        data.put("sourceType","AI_CHAT");data.put("sourceId",t.userMessageId);
        var n=notes.create(t.userId,data);
        return new Result(only(n,"id","title","createdAt"),"笔记已保存",n.get("id").toString(),noteCard(t.userId,n));
      });
    });
    for(String op:List.of("append","update","delete")){
      boolean delete=op.equals("delete");
      r.add("notes",op+"_note",delete?"移入回收站":op.equals("append")?"追加笔记":"覆盖笔记正文",delete?DELETE:CHANGE,delete?"id":"id content:16000",(t,a)->{
        String id=text(a,"id");var n=notes.get(t.userId,id);int version=((Number)n.get("version")).intValue();
        String content=(op.equals("append")?n.get("content")+"\n":"")+text(a,"content");
        var preview=only(n,"id","title","version");preview.put("操作",delete?"移入回收站":op.equals("append")?"追加":"覆盖原正文");
        if(!delete)preview.put("内容",text(a,"content"));
        return new Plan(preview,()->{
          if(delete){if(!Objects.equals(notes.get(t.userId,id).get("version"),n.get("version")))throw ApiException.invalid("笔记已变更");notes.trash(t.userId,id);}
          else notes.update(t.userId,id,Map.of("content",content),version);
          return saved(id,delete?"已移入回收站":"已更新笔记");
        });
      });
    }
  }
  private Map<String,Object> noteCard(long user,Map<String,Object> note){
    var card=only(note,"title","createdAt","wordCount");
    String summary=clip((String)note.get("summary"),96);
    if(!summary.isBlank()&&!summary.equals(note.get("content")))card.put("excerpt",summary);
    if(note.get("folderId")!=null)notes.folders(user).stream().filter(f->f.get("id").equals(note.get("folderId"))).findFirst()
        .ifPresent(f->card.put("folder",f.get("name")));
    if(note.get("tags") instanceof List<?> ids&&!ids.isEmpty())card.put("tags",notes.tags(user).stream()
        .filter(tag->ids.contains(tag.get("id"))).limit(12).map(tag->tag.get("name")).toList());
    return card;
  }
  private void registerKnowledge(ToolRegistry r){
    r.add("knowledge","list_knowledge_bases","列出知识库",READ,"keyword?:80",(t,a)->read(()->knowledge.list(t.userId,text(a,"keyword"),"","updated",1,10).items().stream()
        .map(b->Map.of("id",b.id(),"name",b.name(),"ready",b.readyDocumentCount())).toList(),"已查询知识库"));
    r.add("knowledge","list_documents","文档及解析状态",READ,"baseId keyword?:100",(t,a)->read(()->knowledge.documents(t.userId,text(a,"baseId"),text(a,"keyword"),"","",1,10).items().stream()
        .map(d->Map.of("id",d.id(),"name",d.name(),"status",d.status(),"progress",d.progress())).toList(),"已查询文档状态"));
    r.add("knowledge","retrieve_document_chunks","读取文档分块，每页2块",READ,"id page?:int",(t,a)->read(()->knowledge.chunks(t.userId,text(a,"id"),a.path("page").asInt(1),2),"已读取文档分块"));
    r.add("knowledge","get_document_processing_status","查询文档元数据、解析及索引状态",READ,"id",(t,a)->new Plan(Map.of(),()->{
      var d=knowledge.document(t.userId,text(a,"id"));
      var info=Map.<String,Object>of("name",d.name(),"sourceType",d.sourceType(),"status",d.status(),"progress",d.progress(),"chunkCount",d.chunkCount(),"parsed",d.parsed());
      return new Result(info,"已查询文档状态",d.knowledgeBaseId(),info);
    }));
    r.add("knowledge","delete_document","从知识库删除文档及其分块和索引",DELETE,"id",(t,a)->{
      var d=knowledge.document(t.userId,text(a,"id"));
      var base=knowledge.get(t.userId,d.knowledgeBaseId());
      return new Plan(Map.of("知识库",base.name(),"文档",d.name(),"ID",d.id(),"影响","移除文档、分块及其索引，不可撤销"),()->{
        knowledge.action(t.userId,d.id(),"delete",d.indexVersion());return saved(base.id(),"已从知识库移除文档");
      });
    });
    r.add("knowledge","search_knowledge_base","按库配置检索，保留文档名称、页码和块号",READ,"baseId question:1000",(t,a)->new Plan(Map.of(),()->{
      String base=text(a,"baseId");var hits=retrieval.retrieve(t.userId,List.of(base),new Query(text(a,"question"),3,null,null,List.of())).citations();
      var citations=hits.stream().map(hit->{
        var ref=new LinkedHashMap<String,Object>();
        ref.put("id",hit.id());ref.put("documentId",hit.documentId());ref.put("documentName",hit.documentName());
        ref.put("chunkIndex",hit.chunkIndex());if(hit.pageNumber()!=null)ref.put("pageNumber",hit.pageNumber());
        return ref;
      }).toList();
      return new Result(hits,"检索到 "+hits.size()+" 条引用",base,Map.of("baseName",knowledge.get(t.userId,base).name(),"citations",citations));
    }));
    r.add("knowledge","create_knowledge_base","创建知识库",CREATE,"name:80 description?:500 category?:40",(t,a)->new Plan(Map.of("名称",text(a,"name"),"说明",text(a,"description"),"分类",text(a,"category")),()->{
      var b=knowledge.save(t.userId,null,new Settings(text(a,"name"),text(a,"description"),a.path("category").asText(null),null,null,null,null,null,null,null,null,null,null,null,null));return saved(b.id(),"已创建知识库");
    }));
    for(String kind:List.of("note","recording","ocr")) {
      String label=switch(kind){case "note"->"学习笔记";case "recording"->"云录音转写及总结";default->"已入库 OCR 结果";};
      r.add("knowledge","import_"+kind+"_to_knowledge_base","导入"+label+"快照，可能调用目标库配置的模型",CREATE,"baseId id",(t,a)->{
        var b=knowledge.get(t.userId,text(a,"baseId"));String id=text(a,"id");
        return new Plan(Map.of(label,id,"目标知识库",b.name(),"知识库 ID",b.id()),()->{
          String doc=switch(kind){
            case "note"->knowledge.importNote(t.userId,b.id(),id).id();
            case "recording"->recordings.knowledge(t.userId,id,b.id());
            default->knowledge.importOcr(t.userId,b.id(),id).id();
          };
          return new Result(Map.of("id",doc),"已提交处理，索引状态请查询文档",b.id());
        });
      });
    }
    r.add("knowledge","list_attachments","本条用户消息的附件",READ,"",(t,a)->read(()->files.linked(t.userId,t.userMessageId).stream().map(f->Map.of("id",f.id(),"name",f.name(),"status",f.status())).toList(),"已查询本条消息的附件"));
    r.add("knowledge","add_document_to_knowledge_base","导入当前消息附件，不代表已索引",CREATE,"baseId attachmentId",(t,a)->{
      var file=files.linked(t.userId,t.userMessageId).stream().filter(f->f.id().equals(text(a,"attachmentId"))).findFirst().orElseThrow(ApiException::missing);
      var b=knowledge.get(t.userId,text(a,"baseId"));
      return new Plan(Map.of("文件",file.name(),"知识库",b.name(),"ID",b.id()),()->{
        var d=knowledge.attach(t.userId,b.id(),new Import(file.id(),file.name(),"ATTACHMENT",file.id(),null));
        return new Result(Map.of("id",d.id(),"status",d.status()),"文档已提交："+d.status(),b.id());
      });
    });
  }
  private void registerMedia(ToolRegistry r){
    r.add("recordings","list_recordings","列出本人云端录音和聊天音频，各每页10条，不含仅保存在浏览器的录音",READ,"page?:int",(t,a)->read(()->{
      int page=a.path("page").asInt(1);
      var cloud=recordings.list(t.userId,null,null,10,(page-1)*10).stream().map(item->Map.of("id",item.id(),
          "title",item.title(),"transcription",item.transcriptionStatus(),"summary",item.summaryStatus(),"createdAt",item.createdAt().toString())).toList();
      return Map.of("recordings",cloud,"attachments",files.recordings(t.userId,page));
    },"已查询云端录音和音频附件"));
    r.add("recordings","get_recording_transcript","分页读取已有转写，每页3000字符，不触发新转写",READ,"id page?:int",(t,a)->new Plan(Map.of(),()->{
      String id=text(a,"id"),transcript;
      Map<String,Object> info;
      try {
        var item=recordings.detail(t.userId,id);
        info=Map.of("name",item.title(),"status",item.transcriptionStatus());
        transcript=item.transcriptText();
      } catch(ApiException e) {
        if(e.status()!=404)throw e;
        var f=files.get(t.userId,id);
        if(!f.mime().startsWith("audio/"))throw ApiException.missing();
        info=Map.of("name",f.name(),"status",f.status());
        transcript="READY".equals(f.status())?files.extracted(t.userId,f.id()):null;
      }
      if(transcript==null)return new Result(info,"转写尚不可用",null,info);
      int start=Math.min((a.path("page").asInt(1)-1)*3000,transcript.length());
      int end=Math.min(start+3000,transcript.length());
      var data=new LinkedHashMap<>(info);
      data.put("text",transcript.substring(start,end));data.put("hasMore",end<transcript.length());
      return new Result(data,start==end?"此页没有转写内容":"已读取音频转写",null,info);
    }));
    r.add("recordings","analyze_recording","用默认文本模型异步总结云端录音或提取知识点，提交不等于完成",CHANGE,"id type:summary|points",(t,a)->{
      var item=recordings.detail(t.userId,text(a,"id"));String type=text(a,"type");
      return new Plan(Map.of("录音",item.title(),"操作",type.equals("points")?"提取知识点":"生成总结","模型","默认文本模型"),()->{
        recordings.start(t.userId,item.id(),type,null);
        return saved(item.id(),"已提交处理任务，请在智能录音查看结果");
      });
    });
    r.add("recordings","save_recording_note","将云端录音的转写、已有总结和知识点保存为笔记，已关联时返回原笔记",CREATE,"id",(t,a)->{
      var item=recordings.detail(t.userId,text(a,"id"));
      return new Plan(Map.of("录音",item.title(),"ID",item.id()),()->saved(recordings.note(t.userId,item.id()),"已关联学习笔记"));
    });
    r.add("ocr","list_ocr_records","列出已导入本人知识库的 OCR 文档，每页10项",READ,"page?:int",(t,a)->read(()->
        knowledge.ocrRecords(t.userId,a.path("page").asInt(1)).stream().map(d->Map.of("id",d.id(),"name",d.name(),
            "status",d.status(),"parsed",d.parsed(),"createdAt",d.createdAt())).toList(),"已查询 OCR 文档"));
    r.add("ocr","get_ocr_result","读取已有 OCR 文档分块，每页2块，不重新识别",READ,"id page?:int",(t,a)->new Plan(Map.of(),()->{
      var d=knowledge.document(t.userId,text(a,"id"));
      if(!"OCR".equals(d.sourceType()))throw ApiException.missing();
      var info=Map.<String,Object>of("name",d.name(),"status",d.status(),"parsed",d.parsed(),"chunkCount",d.chunkCount());
      var data=new LinkedHashMap<>(info);
      boolean available=d.parsed()&&d.chunkCount()>0;
      if(available)data.put("chunks",knowledge.chunks(t.userId,d.id(),a.path("page").asInt(1),2));
      return new Result(data,available?"已查询 OCR 分块":"暂无可读 OCR 分块",d.knowledgeBaseId(),info);
    }));
  }
  private void registerWorkspace(ToolRegistry r){
    r.add("workspace","get_learning_preferences","学习偏好与目标",READ,"",(t,a)->read(()->preferences.get(t.userId),"已读取学习偏好"));
    r.add("workspace","get_weekly_learning_stats","今日、本周学习时长与统计",READ,"",(t,a)->new Plan(Map.of(),()->{
      var s=workspace.statistics(t.userId);var card=new LinkedHashMap<String,Object>();
      card.put("todaySeconds",s.todaySeconds());card.put("weekSeconds",s.weekSeconds());card.put("weekCompleted",s.weekCompleted());
      card.put("weekPlanned",s.weekPlanned());card.put("streak",s.streak());
      if(s.weekCompletionPercent()!=null)card.put("weekCompletionPercent",s.weekCompletionPercent());
      return new Result(s,"本周学习统计",null,card);
    }));
    r.add("workspace","get_learning_progress","学习进度及目标完成度",READ,"",(t,a)->new Plan(Map.of(),()->{
      var p=workspace.overview(t.userId).progress();var card=new LinkedHashMap<String,Object>();
      card.put("studySeconds",p.studySeconds());card.put("planned",p.planned());card.put("completed",p.completed());
      if(p.percent()!=null)card.put("percent",p.percent());if(p.targetMinutes()!=null)card.put("targetMinutes",p.targetMinutes());
      return new Result(p,"今日学习进度",null,card);
    }));
    r.add("workspace","list_learning_tasks","学习待办，日期 YYYY-MM-DD",READ,"date:10",(t,a)->read(()->workspace.list(t.userId,LocalDate.parse(text(a,"date")),false,10,0),"已查询学习待办"));
    r.add("workspace","create_learning_task","创建学习待办，scheduledAt 为用户时区 YYYY-MM-DDTHH:mm，不是自动任务",CREATE,"title:200 scheduledAt:16 description?:1000",(t,a)->{
      var at=LocalDateTime.parse(text(a,"scheduledAt")).atZone(ZoneId.of(preferences.get(t.userId).timezone()));
      var todo=new Todo(text(a,"title"),text(a,"description"),Priority.NORMAL,at.toInstant(),null,Source.CHAT,t.conversationId);
      return new Plan(Map.of("待办",todo.title(),"时间",BusinessTime.display(at),"说明",todo.description()),()->saved(todos.create(t.userId,todo).id(),"已创建学习待办"));
    });
    r.add("workspace","complete_learning_task","将待办标为完成",CHANGE,"id",(t,a)->{
      var todo=todos.snapshot(t.userId,text(a,"id"));
      if(!LearningTodos.isPending(todo.status()))throw ApiException.invalid("待办已完成或已取消");
      var at=todo.scheduledAt().atZone(ZoneId.of(preferences.get(t.userId).timezone()));
      return new Plan(Map.of("待办 ID",todo.id(),"待办",todo.title(),"时间",BusinessTime.display(at),"操作","标为完成"),
          ()->saved(todos.complete(t.userId,todo).id(),"待办已完成"));
    });
  }
}
