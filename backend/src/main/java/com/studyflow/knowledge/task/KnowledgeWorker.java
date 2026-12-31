package com.studyflow.knowledge.task;

import com.studyflow.logging.*;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.studyflow.common.ApiException;
import com.studyflow.knowledge.entity.*;
import com.studyflow.knowledge.mapper.*;
import com.studyflow.knowledge.rag.*;
import com.studyflow.model.adapter.RetrievalAdapter;
import com.studyflow.model.client.CallControl;
import com.studyflow.model.enums.ModelProtocolEnum;
import com.studyflow.notification.event.*;
import com.studyflow.workspace.mapper.WorkspaceReadRepository;
import org.springframework.context.ApplicationEventPublisher;
import jakarta.annotation.PreDestroy;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

@Component
public class KnowledgeWorker {
  private final ThreadPoolExecutor workers=new ThreadPoolExecutor(2,2,30,TimeUnit.SECONDS,new SynchronousQueue<>());
  private final ExecutorService janitor=Executors.newSingleThreadExecutor();
  private final java.util.concurrent.atomic.AtomicBoolean cleaning=new java.util.concurrent.atomic.AtomicBoolean();
  private final KnowledgeMapper bases;
  private final ApplicationEventPublisher notifications;
  private final DocumentMapper docs;
  private final ChunkMapper chunks;
  private final KnowledgeExtractor extractor;
  private final RetrievalAdapter vectors;
  private final QdrantStore store;
  private final TransactionTemplate tx;
  private final WorkspaceReadRepository workspace;
  private final com.studyflow.learning.KnowledgePoints points;
  public KnowledgeWorker(KnowledgeMapper bases,DocumentMapper docs,ChunkMapper chunks,KnowledgeExtractor extractor,
      RetrievalAdapter vectors,QdrantStore store,TransactionTemplate tx,ApplicationEventPublisher notifications,
      WorkspaceReadRepository workspace,com.studyflow.learning.KnowledgePoints points) {
    this.points=points;
    this.notifications=notifications;
    this.bases=bases;this.docs=docs;this.chunks=chunks;this.extractor=extractor;this.vectors=vectors;this.store=store;this.tx=tx;
    this.workspace=workspace;
  }
  @PreDestroy public void stop() { workers.shutdownNow();janitor.shutdownNow(); }
  @Scheduled(initialDelayString="${studyflow.knowledge.start-delay:4000}",fixedDelay=1200)
  public void poll() {
    Trace.independent(this::dispatchDue).run();
  }
  private void dispatchDue() {
    if(workers.getActiveCount()>=2) return;
    for(var row:docs.due(Instant.now())) {
      try { workers.execute(Trace.independent(()->process(row))); }
      catch(RejectedExecutionException busy) { Events.warn("worker","dispatch_deferred",busy,"documentId",row.id);return; }
    }
  }
  @Scheduled(initialDelayString="${studyflow.knowledge.cleanup-start-delay:10000}",fixedDelay=5000)
  public void cleanup() {
    if(!cleaning.compareAndSet(false,true)) return;
    janitor.execute(Trace.independent(()->{
      try {
        for(var job:docs.cleanups(Instant.now())) {
          try { store.remove(job);docs.done(job.indexVersion()); }
          catch(ApiException ex) { Events.warn("worker","index_cleanup_deferred",ex,"documentId",job.documentId());docs.defer(job.indexVersion(),Instant.now().plusSeconds(60)); }
        }
      } finally { cleaning.set(false); }
    }));
  }
  private KnowledgeDocument claim(KnowledgeDocument row) {
    return tx.execute(s->{
      var d=docs.lock(row.userId,row.id);var now=Instant.now();
      if(d==null || !d.indexVersion.equals(row.indexVersion)) return null;
      if(!d.status.equals("QUEUED")) {
        if(d.leaseUntil==null || !d.leaseUntil.isBefore(now)) return null;
        d.recoveryCount++;
        if(d.collectionName!=null) docs.retire(d,now.plusSeconds(30));
        chunks.clear(d.userId,d.id);d.indexVersion=UUID.randomUUID().toString();d.collectionName=null;d.dimension=null;d.modelKey=null;d.chunkCount=0;d.parsed=false;
      }
      d.status="PARSING";d.progress=0;d.leaseUntil=now.plusSeconds(240);d.updatedAt=now;docs.updateById(d);return d;
    });
  }
  private void stage(KnowledgeDocument job,String state,int progress,Consumer<KnowledgeDocument> changes) {
    tx.executeWithoutResult(s->{
      boolean done=Set.of("FAILED","READY","PARSED").contains(state);
      // Serialize sibling completions before checking for the last outstanding document.
      if(done && job.batchId!=null && bases.lock(job.userId,job.knowledgeBaseId)==null) throw new CancellationException();
      var d=docs.lock(job.userId,job.id);
      if(d==null || !job.indexVersion.equals(d.indexVersion) || d.leaseUntil==null) throw new CancellationException();
      d.updatedAt=Instant.now();d.status=state;d.progress=progress;d.leaseUntil=done?null:d.updatedAt.plusSeconds(240);
      changes.accept(d);docs.updateById(d);
      if(done || state.equals("CHUNKING")) {
        boolean batch=d.batchId!=null && docs.selectCount(Wrappers.<KnowledgeDocument>query().eq("user_id",d.userId).eq("batch_id",d.batchId))>1;
        boolean vision=job.scanPdf||job.mimeType!=null&&job.mimeType.startsWith("image/")&&(job.extractedText==null||job.extractedText.isBlank());
        if(state.equals("CHUNKING")) workspace.recordDocument(d.id,d.indexVersion,d.userId,vision,d.updatedAt);
        if(state.equals("FAILED")) notify(d,d.parsed?NoticeKind.INDEX_FAILED:vision?NoticeKind.OCR_FAILED:NoticeKind.KNOWLEDGE_FAILED);
        if(!batch&&state.equals("CHUNKING")) notify(d,vision?NoticeKind.OCR_DONE:NoticeKind.PARSED);
        if(!batch&&state.equals("READY")) notify(d,NoticeKind.INDEXED);
        if(done && batch && docs.pending(d.userId,d.batchId)==0) {
          var outcomes=docs.selectList(Wrappers.<KnowledgeDocument>query().select("status").eq("user_id",d.userId).eq("batch_id",d.batchId));
          long indexed=outcomes.stream().filter(x->x.status.equals("READY")).count();
          long failed=outcomes.stream().filter(x->x.status.equals("FAILED")).count();
          String summary="共 "+outcomes.size()+" 份，已索引 "+indexed+" 份，失败 "+failed+" 份";
          notifications.publishEvent(new Notice(d.userId,NoticeKind.BATCH,d.knowledgeBaseId,d.batchId,Instant.now(),summary,Set.of("in_app","email","qqbot")));
        }
      }
    });
  }
  private void notify(KnowledgeDocument d,NoticeKind kind) {
    notifications.publishEvent(new Notice(d.userId,kind,d.knowledgeBaseId,d.indexVersion,Instant.now(),d.name,Set.of("in_app","email","qqbot")));
  }
  private void check(KnowledgeDocument d) {
    if(Thread.currentThread().isInterrupted() || !docs.exists(Wrappers.<KnowledgeDocument>query().eq("id",d.id)
        .eq("user_id",d.userId).eq("index_version",d.indexVersion).isNotNull("lease_until"))) throw new CancellationException();
  }
  public void process(KnowledgeDocument row) {
    Trace.bind("documentId",row.id);Trace.bind("userId",row.userId);
    var d=claim(row);if(d==null) return;
    long began=System.nanoTime();String phase="base_lookup";
    try {
      if(d.recoveryCount>3) throw ApiException.invalid("任务连续中断，已停止自动恢复，请检查服务后手动重试");
      var b=bases.selectOne(Wrappers.<KnowledgeBase>lambdaQuery().eq(KnowledgeBase::getUserId,d.userId).eq(KnowledgeBase::getId,d.knowledgeBaseId));
      if(b==null) return;
      phase=d.scanPdf||d.mimeType!=null&&d.mimeType.startsWith("image/")&&(d.extractedText==null||d.extractedText.isBlank())?"ocr":"extract";
      Events.info("worker","parse_started","phase",phase);
      check(d);String text=extractor.extract(d,b,progress->stage(d,"PARSING",progress,x->{}),()->check(d));
      if(text==null || text.isBlank() || text.length()>1000000) throw ApiException.invalid("无可用正文或超出长度限制");
      Events.info("worker","parse_completed","phase",phase,"ms",Events.ms(began));
      phase="chunking";
      stage(d,"CHUNKING",15,x->{docs.cache(d.userId,d.id,d.indexVersion,text);x.parsed=true;x.reparse=false;x.scanPdf=false;x.notice=d.notice;});
      points.submit(d.userId,"document",d.id,d.indexVersion);
      var parts=new StructuredSplitter(b,d).split(text);
      boolean index=!b.embeddingModelId.isBlank();
      stage(d,index?"EMBEDDING":"PARSED",index?25:100,x->{for(var part:parts) chunks.insert(part);x.chunkCount=parts.size();});
      Events.info("worker","chunks_saved","count",parts.size(),"ms",Events.ms(began));
      if(!index) return;
      phase="configure_vectors";
      store.checkConnection();var target=vectors.target(d.userId,b.embeddingModelId,ModelProtocolEnum.OPENAI_EMBEDDINGS);
      int dimension=0;String collection=null;
      for(int start=0;start<parts.size();start+=16) {
        var batch=parts.subList(start,Math.min(start+16,parts.size()));int progress=25+start*70/parts.size();
        if(start>0) stage(d,"EMBEDDING",progress,x->{});
        check(d);
        phase="embedding";
        var values=vectors.embed(target,batch.stream().map(c->c.content).toList(),new CallControl());
        phase="indexing";
        if(start==0) { dimension=values.get(0).length;collection=store.collection(target.key(),dimension);store.ensure(collection,dimension); }
        if(values.get(0).length!=dimension) throw ApiException.invalid("向量维度变化，请重新索引");
        String name=collection;
        stage(d,"INDEXING",progress,x->{x.collectionName=name;x.modelKey=target.key();x.dimension=values.get(0).length;});
        check(d);store.upsert(name,d,target.model(),target.key(),batch,values);
      }
      phase="verify_index";
      check(d);
      if(store.count(collection,d)!=parts.size())
        throw new ApiException(503,"QDRANT_INDEX_INCOMPLETE","Qdrant 向量数量与分块数量不一致，请重新索引");
      phase="finalize";stage(d,"READY",100,x->{});
      Events.info("worker","index_completed","count",parts.size(),"ms",Events.ms(began));
    } catch(CancellationException ignored) { Events.info("worker","index_cancelled","phase",phase); }
    catch(InterruptedException e) { Thread.currentThread().interrupt();Events.warn("worker","index_interrupted",e,"phase",phase); }
    catch(Exception e) {
      Events.error("worker","document_failed",e,"phase",phase,"ms",Events.ms(began));
      try { stage(d,"FAILED",0,x->{
        x.scanPdf=false;x.errorMessage=e instanceof ApiException?e.getMessage():"处理失败，请检查资料格式及服务配置";
        if(x.collectionName!=null) { docs.retire(x,Instant.now().plusSeconds(30));x.collectionName=null; }
      }); } catch(CancellationException ignored) { /* Version superseded. */ }
    }
  }
}
