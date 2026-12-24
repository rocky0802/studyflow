package com.studyflow.chat.stream;

import com.studyflow.chat.dto.ChatDtos.StartEvent;
import com.studyflow.model.client.*;
import com.studyflow.model.client.AiModelClient.*;
import com.studyflow.model.entity.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public final class GenerationTask {
  public final String id,conversationId,userMessageId,messageId;
  public final long userId;
  public final AiProvider provider;
  public final AiModel model;
  public final ChatInput input;
  public final CallControl control=new CallControl();
  public final AtomicBoolean finalized=new AtomicBoolean();
  public final SseEmitter emitter;
  private final StringBuilder content=new StringBuilder(),reasoning=new StringBuilder();
  private Usage usage;
  public GenerationTask(String id,long user,String conversation,String userMessage,String message,AiProvider provider,AiModel model,ChatInput input,SseEmitter emitter) {
    this.id=id;userId=user;conversationId=conversation;userMessageId=userMessage;messageId=message;this.provider=provider;this.model=model;this.input=input;this.emitter=emitter;
  }
  public synchronized void append(Chunk chunk) {
    if(content.length()+chunk.content().length()+reasoning.length()+chunk.reasoning().length()>1000000) throw new UpstreamException(null,"OUTPUT_LIMIT","回复超过服务输出长度限制");
    content.append(chunk.content());reasoning.append(chunk.reasoning());if(chunk.usage()!=null) usage=chunk.usage();
  }
  public synchronized String content() { return content.toString(); }
  public synchronized String reasoning() { return reasoning.toString(); }
  public synchronized Usage usage() { return usage; }
  public synchronized void event(String name,Object body) {
    if(emitter==null) return;
    try { emitter.send(SseEmitter.event().name(name).data(body)); }
    catch(Exception e) { control.cancel();throw new java.util.concurrent.CancellationException("Client disconnected"); }
  }
  public StartEvent start() { return new StartEvent(conversationId,id,userMessageId,messageId); }
}
