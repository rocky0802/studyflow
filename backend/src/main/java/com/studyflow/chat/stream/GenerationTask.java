package com.studyflow.chat.stream;
import com.studyflow.logging.*;

import com.studyflow.chat.dto.ChatDtos.StartEvent;
import com.studyflow.model.client.*;
import com.studyflow.model.client.AiModelClient.*;
import com.studyflow.model.entity.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import java.util.concurrent.atomic.AtomicBoolean;

public final class GenerationTask {
  public java.util.List<com.studyflow.attachment.vo.AttachmentVO> attachments=java.util.List.of();
  public com.studyflow.attachment.entity.Attachment revisionSource;
  public com.studyflow.attachment.service.AttachmentRevision.Output revisionOutput;
  public Long firstTextMs,elapsedMs;
  public final String id,conversationId,userMessageId,messageId;
  public boolean structured;
  public final long userId;
  public final AiProvider provider;
  public final AiModel model;
  public final ChatInput input;
  public String learningQuestion,memoryNotice;
  public int contextWindow;
  public boolean streamModel;
  public boolean agent;
  public String agentStatus;
  public int agentSequence;
  public final boolean learningProfileApplied;
  public final CallControl control=new CallControl();
  public final AtomicBoolean finalized=new AtomicBoolean();
  public final SseEmitter emitter;
  public final java.util.Map<String,String> context=Trace.capture();
  private final AtomicBoolean detached=new AtomicBoolean();
  public volatile String phase="pending";
  public String searchQuestion;
  public volatile java.util.List<com.studyflow.chat.dto.ChatTools.Source> webSources=java.util.List.of();
  public volatile String webSearchNotice;
  public int searchBudget;
  public volatile boolean shutdown;
  private long checkpoint;
  private final StringBuilder content=new StringBuilder(),reasoning=new StringBuilder();
  private Usage usage;
  public GenerationTask(String id,long user,String conversation,String userMessage,String message,AiProvider provider,AiModel model,ChatInput input,boolean learningProfileApplied,SseEmitter emitter) {
    this.learningProfileApplied=learningProfileApplied;
    this.id=id;userId=user;conversationId=conversation;userMessageId=userMessage;messageId=message;this.provider=provider;this.model=model;this.input=input;this.emitter=emitter;
  }
  public synchronized void append(Chunk chunk) {
    control.check();
    if(content.length()+chunk.content().length()+reasoning.length()+chunk.reasoning().length()>1000000) throw new UpstreamException(null,"OUTPUT_LIMIT","回复超过服务输出长度限制");
    content.append(chunk.content());reasoning.append(chunk.reasoning());if(chunk.usage()!=null) usage=chunk.usage();
  }
  public synchronized String content() { return content.toString(); }
  public synchronized String reasoning() { return reasoning.toString(); }
  public synchronized Usage usage() { return usage; }
  public boolean detached(){return detached.get();}
  public void detach(String reason,Throwable failure){
    if(!detached.compareAndSet(false,true))return;
    try(var scope=Trace.use(context)){
      Events.warn("chat","sse_detached",failure,"kind",reason,"phase",phase,"continuing",!control.cancelled()&&!finalized.get());
    }
  }
  public synchronized boolean checkpoint(){
    long now=System.nanoTime();
    if(checkpoint!=0 && now-checkpoint<1_500_000_000L)return false;
    checkpoint=now;return true;
  }
  public synchronized void cancel(){if(!finalized.get())control.cancel();}
  public void event(String name,Object body) {
    if(emitter==null || detached.get()) return;
    try { emitter.send(SseEmitter.event().name(name).data(body)); }
    catch(Exception e) { detach("send",e); }
  }
  public com.studyflow.knowledge.service.RetrievalService.Context knowledge;
  public StartEvent start() { return new StartEvent(conversationId,id,userMessageId,messageId,learningProfileApplied,
      knowledge==null?null:knowledge.selection(),knowledge==null?java.util.List.of():knowledge.result().citations(),input.effort(),memoryNotice,model.displayName(),model.id(),attachments); }
}
