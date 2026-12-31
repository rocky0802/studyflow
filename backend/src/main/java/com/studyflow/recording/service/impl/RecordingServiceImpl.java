package com.studyflow.recording.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.attachment.entity.Attachment;
import com.studyflow.attachment.service.AttachmentService;
import com.studyflow.attachment.storage.AttachmentStorage;
import com.studyflow.common.ApiException;
import com.studyflow.knowledge.dto.KnowledgeRequests.Import;
import com.studyflow.knowledge.service.KnowledgeService;
import com.studyflow.logging.Events;
import com.studyflow.model.enums.*;
import com.studyflow.model.service.ModelService;
import com.studyflow.notes.NoteService;
import com.studyflow.recording.dto.RecordingDtos.*;
import com.studyflow.recording.entity.Recording;
import com.studyflow.recording.mapper.RecordingMapper;
import com.studyflow.recording.service.*;
import com.studyflow.recording.vo.RecordingView;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.util.*;

@Service
public class RecordingServiceImpl implements RecordingService {
  private final RecordingMapper rows;
  private final AttachmentStorage storage;
  private final ObjectMapper json;
  private final RecordingWorker worker;
  private final ModelService models;
  private final NoteService notes;
  private final KnowledgeService knowledge;
  private final AttachmentService attachments;
  public RecordingServiceImpl(RecordingMapper rows,AttachmentStorage storage,ObjectMapper json,RecordingWorker worker,
      ModelService models,NoteService notes,KnowledgeService knowledge,AttachmentService attachments) {
    this.rows=rows;this.storage=storage;this.json=json;this.worker=worker;this.models=models;
    this.notes=notes;this.knowledge=knowledge;this.attachments=attachments;
  }
  public RecordingView.Capabilities capabilities(long user) {
    return new RecordingView.Capabilities(!models.availableModels(user,ModelCapabilityEnum.SPEECH_TO_TEXT,
        ModelProtocolEnum.OPENAI_AUDIO_TRANSCRIPTIONS).isEmpty(),!models.availableModels(user).isEmpty(),storage.limits.audio());
  }
  public RecordingView.Statistics statistics(long user) { return rows.statistics(user); }
  private String write(Object value) {
    try {return json.writeValueAsString(value);} catch(JsonProcessingException e){throw new IllegalStateException(e);}
  }
  private RecordingView view(Recording r) {
    try {
      var marks=Arrays.asList(json.readValue(r.bookmarksJson,Bookmark[].class));
      return new RecordingView(r.id,r.title,r.course,r.scene,r.language,r.durationMs,r.sizeBytes,r.mimeType,
          r.audioKey==null?null:"/api/recordings/"+r.id+"/audio",marks,r.transcriptionStatus,r.transcriptText,
          r.transcriptLanguage,r.summaryStatus,r.summaryText,r.pointsText,r.noteId,r.taskType,r.lastError,
          r.asrModel,r.textModel,r.elapsedMs,r.createdAt,r.updatedAt,r.outlineText,
          Boolean.TRUE.equals(r.hasAiResults)||r.summaryText!=null||r.pointsText!=null||r.outlineText!=null,
          Boolean.TRUE.equals(r.hasTranscript)||r.transcriptText!=null);
    } catch(JsonProcessingException e) { throw new IllegalStateException(e); }
  }
  private Recording require(long user,String id,boolean lock) {
    var r=rows.selectOne(Wrappers.<Recording>query().eq("user_id",user).eq("id",id).last(lock,"FOR UPDATE"));
    if(r==null) throw ApiException.missing();
    return r;
  }
  private Recording withLinkedNote(Recording r) {
    // Trashed notes keep their link until they are permanently deleted.
    if(r.noteId!=null && rows.linkedNote(r.userId,r.noteId)==0) r.noteId=null;
    return r;
  }
  public RecordingView detail(long user,String id) {return view(withLinkedNote(require(user,id,false)));}
  public List<RecordingView> list(long user,String keyword,String scene,int limit,int offset) {
    var query=Wrappers.<Recording>query().eq("user_id",user).isNotNull("audio_key")
        .select(Recording.class,f->f.isSelect()&&!Set.of("transcript_text","summary_text","points_text","outline_text").contains(f.getColumn()));
    query.select(query.getSqlSelect()+", CASE WHEN COALESCE(summary_text,points_text,outline_text) IS NULL THEN 0 ELSE 1 END AS hasAiResults"
        +", CASE WHEN transcript_text IS NULL THEN 0 ELSE 1 END AS hasTranscript");
    if(scene!=null&&!scene.isBlank()) query.eq("scene",scene);
    if(keyword!=null&&!keyword.isBlank()) query.and(q->q.like("title",keyword).or().like("course",keyword).or().like("transcript_text",keyword));
    query.orderByDesc("created_at","id").last("LIMIT "+Math.max(1,Math.min(100,limit))+" OFFSET "+Math.max(0,offset));
    return rows.selectList(query).stream().map(this::view).toList();
  }
  private String extension(String mime) {
    return switch(mime.split(";",2)[0].strip().toLowerCase(Locale.ROOT)) {
      case "audio/wav","audio/x-wav","audio/wave" -> "wav";
      case "audio/mpeg","audio/mp3" -> "mp3";
      case "audio/webm" -> "webm";
      case "audio/mp4","audio/m4a","audio/x-m4a" -> "m4a";
      default -> throw ApiException.invalid("云端仅支持 WAV、MP3、WebM、M4A 音频");
    };
  }
  @Transactional public RecordingView create(long user,Create body) {
    String id=Objects.requireNonNullElseGet(body.id(),()->UUID.randomUUID().toString());
    if(!id.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")) throw ApiException.invalid("录音 ID 无效");
    extension(body.mimeType());
    if(body.sizeBytes()>storage.limits.audio()) throw new ApiException(413,"RECORDING_LIMIT","音频超过上传上限");
    var old=rows.selectOne(Wrappers.<Recording>query().eq("user_id",user).eq("id",id));
    if(old!=null) {
      if(old.sizeBytes!=body.sizeBytes()) throw ApiException.invalid("录音编号已使用");
      return view(old);
    }
    var r=new Recording();r.id=id;r.userId=user;r.title=body.title().strip();r.course=Objects.toString(body.course(),"");
    r.scene=Objects.toString(body.scene(),"其他场景");r.language=Objects.toString(body.language(),"auto");
    r.durationMs=body.durationMs();r.sizeBytes=body.sizeBytes();r.mimeType=body.mimeType();
    r.bookmarksJson=write(Objects.requireNonNullElse(body.bookmarks(),List.of()));
    r.transcriptionStatus=r.summaryStatus="unavailable";r.createdAt=r.updatedAt=Instant.now();
    try {rows.insert(r);} catch(org.springframework.dao.DuplicateKeyException e){ throw new ApiException(409,"RECORDING_ID_USED","录音编号已使用"); }
    return view(r);
  }
  @Transactional public RecordingView upload(long user,String id,InputStream input) {
    var r=require(user,id,true);
    if(r.audioKey!=null) return view(r);
    var a=storage.save(user,"audio."+extension(r.mimeType),input);
    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
      public void afterCompletion(int status) { if(status==STATUS_ROLLED_BACK) storage.remove(a); }
    });
    if(r.sizeBytes!=a.fileSize) throw ApiException.invalid("音频长度与上传声明不符");
    r.audioKey=a.storageKey;r.mimeType=a.mimeType;r.transcriptionStatus="waiting";r.updatedAt=Instant.now();
    rows.updateById(r);
    Events.info("recording","uploaded","recordingId",id);
    return view(r);
  }
  private Attachment file(Recording r) {
    var a=new Attachment();a.userId=r.userId;a.storageKey=r.audioKey;return a;
  }
  private Audio audio(Recording r) {
    if(r.audioKey==null) throw ApiException.invalid("请先上传录音");
    var path=storage.path(file(r));
    if(!Files.isRegularFile(path)) throw ApiException.missing();
    return new Audio(path,r.mimeType,extension(r.mimeType));
  }
  public Audio audio(long user,String id) {return audio(require(user,id,false));}
  @Transactional public RecordingView edit(long user,String id,Edit changes) {
    var r=require(user,id,true);
    var update=Wrappers.<Recording>update().eq("user_id",user).eq("id",id).set("updated_at",Instant.now());
    if(changes.title()!=null) {
      if(changes.title().isBlank()) throw ApiException.invalid("录音标题不能为空");
      update.set("title",changes.title().strip());
    }
    if(changes.course()!=null) update.set("course",changes.course());
    if(changes.scene()!=null) update.set("scene",changes.scene());
    if(changes.language()!=null) update.set("language",changes.language());
    if(changes.durationMs()!=null) update.set("duration_ms",changes.durationMs());
    if(changes.bookmarks()!=null) update.set("bookmarks_json",write(changes.bookmarks()));
    if(changes.transcriptText()!=null) {
      if(r.taskId!=null||r.audioKey==null||changes.transcriptText().isBlank()) throw ApiException.invalid("请在录音处理结束后保存非空转写");
      if(!changes.transcriptText().equals(r.transcriptText)) update.set("transcript_text",changes.transcriptText())
          .set("transcription_status","completed").set("summary_text",null).set("points_text",null).set("outline_text",null)
          .set("summary_status","waiting").set("text_model",null).set("last_error",null);
    }
    if(changes.summaryText()!=null||changes.pointsText()!=null||changes.outlineText()!=null) {
      if(r.taskId!=null||r.transcriptText==null||changes.transcriptText()!=null)
        throw ApiException.invalid("请先完成转写与 AI 处理，再编辑整理结果");
      editedResult(update,"summary_text",changes.summaryText());
      editedResult(update,"points_text",changes.pointsText());
      editedResult(update,"outline_text",changes.outlineText());
      update.set("summary_status","completed").set("last_error",null);
    }
    rows.update(null,update);return detail(user,id);
  }
  private void editedResult(com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<Recording> update,String column,String value) {
    if(value==null) return;
    if(value.isBlank()) throw ApiException.invalid("整理结果不能为空");
    update.set(column,value);
  }
  @Transactional public void delete(long user,String id) {
    var r=require(user,id,true);
    rows.delete(Wrappers.<Recording>query().eq("user_id",user).eq("id",id));
    if(r.audioKey!=null) TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
      public void afterCommit() { storage.remove(file(r)); }
    });
    Events.info("recording","deleted","recordingId",id);
  }
  @Transactional public RecordingView start(long user,String id,String type,Task request) {
    var r=require(user,id,true);
    if(r.taskId!=null) {
      if(r.taskType.equals(type)) return view(r);
      throw ApiException.invalid("录音正在处理中，请稍后重试");
    }
    worker.submit(r,type,request==null?new Task(null,null,null,false,null):request,audio(r));
    return detail(user,id);
  }
  private String content(Recording r,boolean markdown) {
    String h=markdown?"## ":"";
    var text=new StringBuilder();
    if(r.summaryText!=null) text.append(h).append("总结\n\n").append(r.summaryText).append("\n\n");
    if(r.pointsText!=null) text.append(h).append("知识点\n\n").append(r.pointsText).append("\n\n");
    if(r.outlineText!=null) text.append(h).append("学习提纲\n\n").append(r.outlineText).append("\n\n");
    for(var mark:view(r).bookmarks()) text.append("- [").append(mark.timestampMs()/1000).append("s] ").append(mark.title()).append(' ').append(Objects.toString(mark.remark(),"")).append('\n');
    return text.append("\n").append(h).append("转写\n\n").append(Objects.toString(r.transcriptText,"")).toString();
  }
  @Transactional public String note(long user,String id) {
    var r=withLinkedNote(require(user,id,true));
    if(r.noteId!=null) return r.noteId;
    if(r.transcriptText==null || r.taskId!=null) throw ApiException.invalid("请先完成录音处理");
    var note=notes.create(user,Map.of("title",r.title,"content",content(r,true),"sourceType","RECORDING","sourceId",r.id));
    String noteId=note.get("id").toString();
    rows.update(null,Wrappers.<Recording>update().eq("user_id",user).eq("id",id).set("note_id",noteId).set("updated_at",Instant.now()));
    return noteId;
  }
  public String knowledge(long user,String id,String baseId) {
    var r=require(user,id,false);
    if(r.transcriptText==null || r.taskId!=null) throw ApiException.invalid("请先完成录音处理");
    knowledge.get(user,baseId);
    String snapshot="# "+r.title+"\n\n音频范围：0 至 "+r.durationMs+" 毫秒\n\n"+content(r,true);
    var f=attachments.upload(user,"recording.md",new ByteArrayInputStream(snapshot.getBytes(StandardCharsets.UTF_8)));
    try { return knowledge.attach(user,baseId,new Import(f.id(),r.title+".md","RECORDING",id,null)).id(); }
    catch(RuntimeException e) {attachments.remove(user,f.id());throw e;}
  }
  public String export(long user,String id,String format) {
    var r=require(user,id,false);
    return switch(format) {
      case "json" -> write(view(r));
      case "txt" -> r.title+"\n"+content(r,false);
      case "markdown","md" -> "# "+r.title+"\n"+content(r,true);
      default -> throw ApiException.invalid("不支持该导出格式");
    };
  }
}
