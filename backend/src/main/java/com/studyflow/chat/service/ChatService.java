package com.studyflow.chat.service;

import com.studyflow.chat.dto.ChatDtos.*;
import com.studyflow.chat.entity.*;
import com.studyflow.chat.repository.ChatRepository;
import com.studyflow.chat.stream.GenerationTask;
import com.studyflow.common.ApiException;
import com.studyflow.model.client.AiModelClient.*;
import com.studyflow.model.client.CallControl;
import com.studyflow.model.entity.*;
import com.studyflow.model.service.ModelService;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import java.util.*;
import java.util.concurrent.*;

@Service
public class ChatService {
  private final ChatRepository repo;
  private final ModelService models;
  private final ChatContextService contexts;
  private final Executor executor;
  private final TransactionTemplate transaction;
  private final ConcurrentMap<String,GenerationTask> tasks=new ConcurrentHashMap<>();
  private final ScheduledExecutorService heartbeat=Executors.newSingleThreadScheduledExecutor(r->{var t=new Thread(r,"chat-heartbeat");t.setDaemon(true);return t;});
  public ChatService(ChatRepository repo,ModelService models,ChatContextService contexts,@Qualifier("aiExecutor") Executor executor,PlatformTransactionManager manager) {
    this.repo=repo;this.models=models;this.contexts=contexts;this.executor=executor;this.transaction=new TransactionTemplate(manager);
    heartbeat.scheduleAtFixedRate(()->tasks.values().forEach(t->{if(t.emitter!=null&&!t.finalized.get()) try{t.event("heartbeat",Map.of("taskId",t.id));}catch(CancellationException ignored){}}),10,10,TimeUnit.SECONDS);
  }
  public Page<ConversationView> list(long user,String keyword,int page,int pageSize) {
    recover(user);
    page(page,pageSize);if(keyword!=null&&keyword.length()>200) throw ApiException.invalid("搜索内容过长");
    return new Page<>(repo.list(user,keyword,page,pageSize).stream().map(ConversationView::from).toList(),repo.count(user,keyword),page,pageSize);
  }
  public ConversationView create(long user,ConversationRequest r) {
    if(r.modelConfigId()!=null) models.available(user,r.modelConfigId());
    String id=UUID.randomUUID().toString();repo.create(user,id,r.title()==null||r.title().isBlank()?"新对话":r.title().trim(),r.modelConfigId(),r.systemPrompt());
    return ConversationView.from(repo.get(user,id));
  }
  public ConversationView get(long user,String id) { recover(user);return ConversationView.from(repo.get(user,id)); }
  public ConversationView update(long user,String id,ConversationRequest r) {
    var old=repo.get(user,id);if(r.modelConfigId()!=null) models.available(user,r.modelConfigId());
    repo.update(user,id,r.title()==null?old.title():r.title().isBlank()?"新对话":r.title().trim(),r.modelConfigId()==null?old.modelConfigId():r.modelConfigId(),r.systemPrompt()==null?old.systemPrompt():r.systemPrompt(),r.pinned()==null?old.pinned():r.pinned());return get(user,id);
  }
  public void delete(long user,String id) { repo.delete(user,id); }
  public Page<ChatMessage> messages(long user,String id,int page,int size) {
    recover(user);
    page(page,size);var c=repo.get(user,id);var branch=repo.branch(id,c.headMessageId(),10000);
    int end=Math.max(0,branch.size()-(page-1)*size),start=Math.max(0,end-size);
    return new Page<>(branch.subList(start,end),branch.size(),page,size);
  }
  private void page(int page,int size) { if(page<1||page>10000||size<1||size>100) throw ApiException.invalid("分页参数超出范围"); }
  private void recover(long user) { transaction.executeWithoutResult(status->repo.reapExpired(user)); }

  private GenerationTask prepare(long user,CompletionRequest r,String mode,String editId,boolean stream) {
    recover(user);
    Conversation initial=repo.get(user,r.conversationId());
    AiModel model=models.available(user,r.modelConfigId()==null?initial.modelConfigId():r.modelConfigId());
    AiProvider provider=models.provider(user,model.providerId());
    if(stream&&Boolean.FALSE.equals(model.supportsStreaming())) throw ApiException.invalid("该模型已配置为不支持流式输出");
    synchronized(tasks) {
      if(tasks.size()>=16||tasks.values().stream().filter(t->t.userId==user).count()>=2) throw new ApiException(429,"GENERATION_LIMIT","生成任务过多，每个用户最多同时生成两个会话");
      GenerationTask task=transaction.execute(status->{
        String id=UUID.randomUUID().toString();repo.claim(user,initial.id(),id);
        Conversation conversation=repo.get(user,initial.id());
        List<ChatMessage> branch=repo.branch(conversation.id(),conversation.headMessageId(),10000);
        String parent=conversation.headMessageId(),userMessage=UUID.randomUUID().toString(),content=r.content();
        if("regenerate".equals(mode)) {
          if(branch.isEmpty()) throw ApiException.invalid("没有可以重新生成的消息");
          ChatMessage last=branch.get(branch.size()-1);
          if(!"assistant".equals(last.role())||last.parentMessageId()==null) throw ApiException.invalid("只能重新生成最后一条 AI 回复");
          ChatMessage source=repo.message(conversation.id(),last.parentMessageId());
          if(!"user".equals(source.role())) throw ApiException.invalid("无法定位原始用户消息");
          userMessage=source.id();parent=source.parentMessageId();content=source.content();
          branch=repo.branch(conversation.id(),source.id(),64);
        } else if("edit".equals(mode)) {
          ChatMessage source=branch.stream().filter(m->m.id().equals(editId)&&m.role().equals("user")).findFirst().orElseThrow(()->ApiException.invalid("只能编辑当前分支中的用户消息"));
          parent=source.parentMessageId();branch=repo.branch(conversation.id(),parent,64);
        }
        if(!"regenerate".equals(mode)) {
          repo.insert(userMessage,conversation.id(),parent,"user",content,model.id(),model.displayName(),"completed");
          branch=repo.branch(conversation.id(),userMessage,64);
        }
        int output=r.maxTokens()!=null?r.maxTokens():model.maxOutputTokens()!=null?Math.min(model.maxOutputTokens(),32768):2048;
        if(model.maxOutputTokens()!=null&&output>model.maxOutputTokens()) throw ApiException.invalid("输出 Token 超过模型配置上限");
        int window=model.contextWindow()==null?8192:model.contextWindow();
        var turns=contexts.build(r.systemPrompt()==null?conversation.systemPrompt():r.systemPrompt(),branch,window,output);
        var input=new ChatInput(model.modelId(),turns,r.temperature()==null?model.temperature():r.temperature(),r.topP()==null?model.topP():r.topP(),output);
        String message=UUID.randomUUID().toString();repo.insert(message,conversation.id(),userMessage,"assistant","",model.id(),model.displayName(),"generating");
        repo.head(conversation.id(),message);repo.titleIfNew(conversation.id(),content);
        return new GenerationTask(id,user,conversation.id(),userMessage,message,provider,model,input,stream?new SseEmitter(200000L):null);
      });
      if(task==null) throw new IllegalStateException("Missing task");
      tasks.put(task.id,task);return task;
    }
  }

  public CompletionResult complete(long user,CompletionRequest r) {
    GenerationTask task=prepare(user,r,"new",null,false);
    execute(task,false);
    ChatMessage message=repo.message(task.conversationId,task.messageId);
    return new CompletionResult(task.conversationId,task.id,message);
  }
  public SseEmitter stream(long user,CompletionRequest r) { return launch(prepare(user,r,"new",null,true)); }
  public SseEmitter regenerate(long user,RegenerateRequest r) { return launch(prepare(user,new CompletionRequest(r.conversationId(),r.modelConfigId(),"",null,null,null,null),"regenerate",null,true)); }
  public SseEmitter edit(long user,String id,EditRequest r) {
    // Locate via the current user's conversations, never a global message-id lookup.
    String conversation=repoConversationForMessage(user,id);
    return launch(prepare(user,new CompletionRequest(conversation,r.modelConfigId(),r.content(),null,null,null,null),"edit",id,true));
  }
  private String repoConversationForMessage(long user,String id) { return repo.conversationForMessage(user,id); }
  private SseEmitter launch(GenerationTask task) {
    task.emitter.onCompletion(()->{ if(!task.finalized.get()) task.control.cancel(); });
    task.emitter.onError(error->task.control.cancel());
    task.emitter.onTimeout(task.control::cancel);
    try { task.event("start",task.start());executor.execute(()->execute(task,true)); }
    catch(RuntimeException e) { task.control.cancel();finish(task,"failed","生成任务无法启动，请稍后重试");task.emitter.complete();throw new ApiException(503,"QUEUE_FULL","生成任务繁忙，请稍后重试"); }
    return task.emitter;
  }
  private void execute(GenerationTask task,boolean stream) {
    String state="completed",error=null;
    try {
      task.control.check();
      if(stream) models.client(task.provider).streamChat(task.provider,task.input,task.control,chunk->{
        task.control.check();task.append(chunk);
        if(!chunk.content().isEmpty()) task.event("delta",Map.of("content",chunk.content()));
        if(!chunk.reasoning().isEmpty()) task.event("reasoning",Map.of("content",chunk.reasoning()));
        if(chunk.usage()!=null) task.event("usage",chunk.usage());
      });
      else { ChatOutput output=models.client(task.provider).chat(task.provider,task.input,task.control);task.append(new Chunk(output.content(),output.reasoning(),output.usage())); }
      task.control.check();
    } catch(CancellationException e) { state="stopped"; }
    catch(ApiException e) { state=task.control.cancelled()?"stopped":"failed";error="failed".equals(state)?e.getMessage():null; }
    catch(Exception e) { state=task.control.cancelled()?"stopped":"failed";error="failed".equals(state)?"生成过程异常，请稍后重试":null; }
    finally {
      try {
        finish(task,state,error);
        if(stream) {
          try { task.event(state.equals("completed")?"done":state.equals("stopped")?"stopped":"error",Map.of("taskId",task.id,"messageId",task.messageId,"status",state,"message",error==null?"":error)); }
          catch(CancellationException ignored) { /* client no longer receives terminal event; persisted state is authoritative */ }
          task.emitter.complete();
        }
      } catch(Exception persistenceFailure) {
        // No sensitive exception/user content is exposed. A stale lease is recoverable on next generation.
        if(stream) { try{task.event("error",Map.of("code","PERSISTENCE_ERROR","message","回复保存失败，请刷新检查历史记录"));}catch(Exception ignored){} task.emitter.complete(); }
      } finally { tasks.remove(task.id); }
    }
  }
  private void finish(GenerationTask task,String state,String error) {
    if(task.finalized.get()) return;
    transaction.executeWithoutResult(status->{
      repo.finish(task.conversationId,task.messageId,task.content(),task.reasoning(),state,task.usage(),error);
      repo.release(task.conversationId,task.id);
    });
    task.finalized.set(true);tasks.remove(task.id);
  }
  public void stop(long user,String id) {
    GenerationTask task=tasks.get(id);
    if(task==null||task.userId!=user) throw ApiException.missing();
    task.control.cancel();
  }
  @PreDestroy public void shutdown() { heartbeat.shutdownNow();tasks.values().forEach(t->t.control.cancel()); }
}
