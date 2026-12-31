package com.studyflow.knowledge.service.impl;

import com.studyflow.logging.Events;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.common.ApiException;
import com.studyflow.knowledge.dto.KnowledgeRequests.*;
import com.studyflow.knowledge.entity.*;
import com.studyflow.knowledge.mapper.*;
import com.studyflow.knowledge.rag.*;
import com.studyflow.knowledge.service.RetrievalService;
import com.studyflow.knowledge.vo.KnowledgeViews.*;
import com.studyflow.model.adapter.RetrievalAdapter;
import com.studyflow.model.client.CallControl;
import com.studyflow.model.enums.ModelProtocolEnum;
import org.springframework.stereotype.Service;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Service
public class RetrievalServiceImpl implements RetrievalService {
  private final KnowledgeMapper bases;
  private final DocumentMapper docs;
  private final ChunkMapper chunks;
  private final RetrievalAdapter adapter;
  private final QdrantStore store;
  private final ObjectMapper json;
  public RetrievalServiceImpl(KnowledgeMapper bases,DocumentMapper docs,ChunkMapper chunks,RetrievalAdapter adapter,QdrantStore store,ObjectMapper json) {
    this.bases=bases;this.docs=docs;this.chunks=chunks;this.adapter=adapter;this.store=store;this.json=json;
  }
  private static final Set<String> STOP=Set.of("的","了","是","什么","为什","怎么","如何","哪些","请问","是否","的是","是什","the","are","and","for","how","what","where","does","is","to","of","in","on","an");
  private static List<String> terms(String question) {
    var terms=new LinkedHashSet<String>();
    var matcher=java.util.regex.Pattern.compile("[\\p{IsHan}]+|[a-z0-9_]{2,48}").matcher(question.toLowerCase(Locale.ROOT));
    while(matcher.find() && terms.size()<12) {
      String s=matcher.group();if(s.length()<40 && !STOP.contains(s)) terms.add(s);
      if(Character.isIdeographic(s.codePointAt(0))) {
        int[] cp=s.codePoints().toArray();for(int i=0;i+1<cp.length && terms.size()<12;i++) {
          String word=new String(cp,i,2);if(!STOP.contains(word)) terms.add(word);
        }
      }
    }
    return List.copyOf(terms);
  }
  private static ApiException noIndex() { return new ApiException(409,"NO_INDEX","所选资料没有可用索引，请配置 Embedding 并完成重新索引"); }
  public Result retrieve(long user,List<String> ids,Query q) {
    if(q.question()==null || q.question().isBlank() || q.question().length()>8000) throw ApiException.invalid("知识库问题应为 1 至 8000 个字符");
    long start=System.nanoTime();var selected=q.documentIds()==null?List.<String>of():q.documentIds();
    if(ids.isEmpty() || ids.size()>5 || new HashSet<>(ids).size()!=ids.size() || !selected.isEmpty() && ids.size()!=1) throw ApiException.invalid("请选择一至五个知识库，指定资料时仅选择一个库");
    var owned=bases.selectList(Wrappers.<KnowledgeBase>query().eq("user_id",user).in("id",ids));
    if(owned.size()!=ids.size()) throw ApiException.missing();
    owned.sort(Comparator.comparingInt(b->ids.indexOf(b.id)));
    var strategies=new LinkedHashMap<String,String>();
    var groups=new ArrayList<List<Citation>>();var queries=new HashMap<String,float[]>();
    for(var b:owned) {
      String strategy=Objects.requireNonNullElse(q.strategy(),b.strategy);strategies.put(b.id,strategy);
      boolean lexical="KEYWORD".equals(strategy);
      var scope=Wrappers.<KnowledgeDocument>query().eq("user_id",user).eq("knowledge_base_id",b.id).in(!selected.isEmpty(),"id",selected);
      if(lexical) {
        long count=docs.selectCount(scope.eq("parsed",true).gt("chunk_count",0));
        if(count==0 || !selected.isEmpty() && count!=selected.size()) throw new ApiException(409,"NO_CHUNKS","请等待所选资料完成解析分块");
        continue;
      }
      if(b.embeddingModelId.isBlank()) throw noIndex();
      var target=adapter.target(user,b.embeddingModelId,ModelProtocolEnum.OPENAI_EMBEDDINGS);
      if(!selected.isEmpty() && docs.selectCount(scope.eq("status","READY").eq("model_key",target.key()))!=selected.size()) throw noIndex();
      var names=docs.collections(user,b.id,target.key());if(names.size()!=1) throw noIndex();
      store.requireConfigured();
    }
    for(var b:owned) {
      long since=System.nanoTime();String strategy=strategies.get(b.id);
      int k=q.topK()==null?b.topK:q.topK();int n=Math.max(20,k*3);
      String modelKey=null;Map<String,Double> scores=Map.of();
      if(!"KEYWORD".equals(strategy)) {
        var target=adapter.target(user,b.embeddingModelId,ModelProtocolEnum.OPENAI_EMBEDDINGS);modelKey=target.key();
        float[] vector=queries.computeIfAbsent(b.embeddingModelId,key->adapter.embed(target,List.of(q.question()),new CallControl()).get(0));
        String name=store.collection(modelKey,vector.length);
        if(!docs.collections(user,b.id,modelKey).equals(List.of(name))) throw noIndex();
        scores=store.query(name,user,b.id,selected,vector,n,q.threshold()==null?b.similarityThreshold:q.threshold(),q.pageNumber(),q.section());
      }
      var ranks=new LinkedHashMap<String,Double>();int rank=0;
      for(String id:scores.keySet()) ranks.put(id,1.0/(60+(++rank)));
      if(!"VECTOR".equals(strategy)) {
        var words=terms(q.question());rank=0;
        if(!words.isEmpty()) for(String id:chunks.keywords(user,b.id,modelKey,selected,words,n,q.pageNumber(),q.section())) ranks.merge(id,1.0/(60+(++rank)),Double::sum);
      }
      var hits=ranks.isEmpty()?new ArrayList<KnowledgeChunk>():chunks.current(user,b.id,modelKey,selected,List.copyOf(ranks.keySet()),q.pageNumber(),q.section());
      hits.sort(Comparator.comparingDouble((KnowledgeChunk c)->ranks.get(c.id)).reversed().thenComparing(c->c.id));
      String embedding=modelKey==null?null:b.embeddingModelId;
      if(hits.isEmpty()) {bases.logRetrieval(user,b.id,strategy,embedding,null,0,Events.ms(since));continue;}
      hits=hits.subList(0,Math.min(n,hits.size()));
      Events.info("rag","recall","count",hits.size(),"phase",b.rerankModelId.isEmpty()?"rerank_skipped":"rerank_started");
      double[] rerank=b.rerankModelId.isEmpty()?null:adapter.rerank(adapter.target(user,b.rerankModelId,ModelProtocolEnum.RERANK),q.question(),hits.stream().map(c->c.content).toList(),new CallControl());
      if(rerank!=null)Events.info("rag","rerank_completed","count",rerank.length);
      var documents=new HashMap<String,KnowledgeDocument>();
      var matching=Wrappers.<KnowledgeDocument>query().eq("user_id",user).eq("knowledge_base_id",b.id)
          .in("id",hits.stream().map(c->c.documentId).toList());
      if(modelKey==null) matching.eq("parsed",true).gt("chunk_count",0);
      else matching.eq("status","READY").eq("model_key",modelKey);
      for(var d:docs.selectList(matching)) documents.put(d.id,d);
      var group=new ArrayList<Citation>();
      for(int i=0;i<hits.size();i++) {
        var c=hits.get(i);var d=documents.get(c.documentId);
        if(d!=null && d.indexVersion.equals(c.indexVersion)) group.add(new Citation(c.id,b.id,d.id,d.name,c.chunkIndex,c.pageNumber,c.section,c.content,scores.get(c.id),rerank==null?null:rerank[i],i+1,ranks.get(c.id)));
      }
      if(rerank!=null) group.sort(Comparator.comparing(Citation::rerankScore).reversed());
      groups.add(group.stream().limit(k).toList());
      bases.logRetrieval(user,b.id,strategy,embedding,rerank==null?null:b.rerankModelId,Math.min(k,group.size()),Events.ms(since));
    }
    // Scores from different models are not comparable. Interleave the per-base rankings.
    var unique=new LinkedHashMap<String,Citation>();
    for(int i=0;i<20;i++) for(var group:groups) if(i<group.size()) unique.putIfAbsent(group.get(i).content(),group.get(i));
    Events.info("rag","retrieved","count",Math.min(20,unique.size()),"ms",Events.ms(start));
    return new Result(unique.values().stream().limit(q.topK()==null?20:q.topK()).toList(),Events.ms(start),strategies);
  }
  private String encode(Object value) {
    try {return json.writeValueAsString(value);} catch(Exception ex) {throw new IllegalStateException("知识引用无法序列化",ex);}
  }
  public Context prepare(long user,Selection s,String question,int budget) {
    if(s==null || s.baseIds().isEmpty()) return new Context(null,"","",new Result(List.of(),0));
    var result=retrieve(user,s.baseIds(),new Query(question,null,null,null,s.documentIds()));
    if(result.citations().isEmpty() && !s.allowGeneral()) throw new ApiException(409,"NO_MATCH","未检索到相关资料。请调整问题或明确允许使用通用知识。");
    String system=KnowledgePrompt.SYSTEM+(s.allowGeneral()?"可补充通用知识，必须明确标注。":"不要用外部知识填补依据不足的部分。")+"\n";
    int left=Math.min(32000,budget-system.getBytes(StandardCharsets.UTF_8).length-128);
    var used=new ArrayList<Citation>();var rows=new ArrayList<String>();
    for(var c:result.citations()) {
      String line=encode(Map.of("编号",used.size()+1,"资料",c.documentName(),"片段",c.content()));
      int size=line.getBytes(StandardCharsets.UTF_8).length+1;
      if(size>left) continue;left-=size;rows.add(line);used.add(c);
    }
    if(used.isEmpty()&&!result.citations().isEmpty()) throw ApiException.invalid("模型上下文不足，请调整分块或输出上限");
    return new Context(s,system,"[知识库参考数据]\n["+String.join(",",rows)+"]\n[知识库数据结束]\n",new Result(used,result.latencyMs(),result.strategies()));
  }
  public void save(long user,String message,Context c) {
    if(c.selection()!=null) bases.saveTurn(message,user,encode(c.selection()),encode(c.result().citations().stream().map(Source::of).toList()),c.result().latencyMs());
  }
  private record Source(String id,Double score,Double rerank,int rank,Double rankScore) {
    static Source of(Citation c) {return new Source(c.id(),c.score(),c.rerankScore(),c.originalRank(),c.rankScore());}
  }
  public Selection selection(long user,String message) {
    var raw=bases.selection(user,message);if(raw==null) return null;
    try {return json.readValue(raw,Selection.class);} catch(Exception ex) {throw ApiException.invalid("请重新选择知识库",ex);}
  }
  public List<Citation> sources(long user,String message) {
    var raw=bases.sources(user,message);if(raw==null) return List.of();Source[] rows;
    try { rows=json.readValue(raw,Source[].class); } catch(Exception ex) {throw ApiException.invalid("来源记录无法读取",ex);}
    if(rows.length==0) return List.of();
    var byId=new HashMap<String,KnowledgeChunk>();
    for(var c:chunks.selectList(Wrappers.<KnowledgeChunk>query().eq("user_id",user).in("id",Arrays.stream(rows).map(Source::id).toList()))) byId.put(c.id,c);
    var documents=new HashMap<String,KnowledgeDocument>();
    if(!byId.isEmpty()) for(var d:docs.selectList(Wrappers.<KnowledgeDocument>query().eq("user_id",user).eq("parsed",true).gt("chunk_count",0)
        .in("id",byId.values().stream().map(c->c.documentId).distinct().toList()))) documents.put(d.id,d);
    var result=new ArrayList<Citation>();
    for(var row:rows) {
      var c=byId.get(row.id);var d=c==null?null:documents.get(c.documentId);
      result.add(d==null||!d.indexVersion.equals(c.indexVersion)||!d.knowledgeBaseId.equals(c.knowledgeBaseId)?new Citation(row.id,"","","来源已删除或重建",0,null,null,"",null,null,row.rank,null):
        new Citation(c.id,c.knowledgeBaseId,c.documentId,d.name,c.chunkIndex,c.pageNumber,c.section,c.content,row.score,row.rerank,row.rank,row.rankScore));
    }
    return result;
  }
}
