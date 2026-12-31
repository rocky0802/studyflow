package com.studyflow.knowledge.rag;

import com.fasterxml.jackson.databind.*;
import com.studyflow.common.ApiException;
import com.studyflow.common.LazyHttpClient;
import com.studyflow.logging.Events;
import com.studyflow.knowledge.entity.*;
import com.studyflow.knowledge.mapper.DocumentMapper.Cleanup;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Component
public class QdrantStore {
  private final LazyHttpClient client=new LazyHttpClient(Duration.ofSeconds(3));
  private final ObjectMapper json;
  private final String url,key;
  public QdrantStore(ObjectMapper json,@Value("${QDRANT_URL:}") String url,@Value("${QDRANT_API_KEY:}") String key) {
    this.json=json;this.url=url.replaceAll("/+$","");this.key=key;
  }
  public void requireConfigured() {
    if(url.isBlank()) throw new ApiException(503,"NO_QDRANT","尚未配置 Qdrant，语义索引不可用");
  }
  public void checkConnection() { request("GET","",null); }
  private ApiException unavailable(String detail) { return new ApiException(503,"QDRANT_UNAVAILABLE",detail); }
  private JsonNode request(String method,String path,Object data,int... tolerated) {
    requireConfigured();
    long start=System.nanoTime();
    try {
      var base=URI.create(url);
      if(!Set.of("http","https").contains(Objects.toString(base.getScheme(),"")) || base.getHost()==null
          || base.getUserInfo()!=null || base.getQuery()!=null || base.getFragment()!=null)
        throw unavailable("QDRANT_URL 必须是有效的 HTTP 或 HTTPS 服务地址");
      var b=HttpRequest.newBuilder(URI.create(url+"/collections"+(path.isEmpty()?"":"/"+path))).timeout(Duration.ofSeconds(15)).header("Content-Type","application/json");
      if(!key.isBlank()) b.header("api-key",key);
      b.method(method,data==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(data)));
      var response=client.get().send(b.build(),HttpResponse.BodyHandlers.ofByteArray());
      Events.info("rag","qdrant_response","method",method,"status",response.statusCode(),"ms",Events.ms(start));
      int status=response.statusCode();
      for(int code:tolerated) if(status==code) return null;
      if(status==401 || status==403) throw new ApiException(503,"QDRANT_AUTH_FAILED","Qdrant 拒绝访问，请检查 API Key 和访问权限");
      if(status==404) throw new ApiException(503,"QDRANT_COLLECTION_MISSING","Qdrant 索引集合不存在，请检查服务地址或重新索引");
      if(status/100!=2) throw unavailable("Qdrant 请求失败（HTTP "+status+"）");
      var root=json.readTree(response.body());
      if(root==null || !"ok".equals(root.path("status").asText()) || !root.hasNonNull("result"))
        throw unavailable("Qdrant 返回了无法识别的响应，请检查服务地址和版本");
      return root.path("result");
    } catch(ApiException e) { throw e; }
    catch(IllegalArgumentException e) { throw unavailable("Qdrant 地址或鉴权配置无效"); }
    catch(HttpTimeoutException e) { throw unavailable("连接或请求 Qdrant 超时，请检查网络和服务状态"); }
    catch(ConnectException e) { throw unavailable("无法连接 Qdrant，请检查服务地址、端口和网络"); }
    catch(Exception e) {
      if(e instanceof InterruptedException)Thread.currentThread().interrupt();
      throw unavailable("Qdrant 通信失败，请检查网络、服务地址和响应格式");
    }
  }
  public String collection(String key,int dimension) { return "studyflow_v1_"+key.substring(0,32)+"_"+dimension; }
  public void ensure(String name,int dimension) {
    var existing=request("GET",name,null,404);
    if(existing==null) {
      request("PUT",name,Map.of("vectors",Map.of("size",dimension,"distance","Cosine")),400,409);
      existing=request("GET",name,null);
    }
    var config=existing.at("/config/params/vectors");
    if(config.path("size").asInt()!=dimension || !"Cosine".equals(config.path("distance").asText()))
      throw unavailable("Qdrant 集合的向量维度或距离算法与配置不一致");
  }
  public void upsert(String name,KnowledgeDocument document,String embeddingModel,String modelKey,
      List<KnowledgeChunk> chunks,List<float[]> vectors) {
    var points=new ArrayList<Object>();
    String now=Instant.now().toString();
    for(int i=0;i<chunks.size();i++) {
      var c=chunks.get(i);
      var payload=new HashMap<String,Object>();
      payload.put("user_id",c.userId);payload.put("knowledge_base_id",c.knowledgeBaseId);
      payload.put("document_id",c.documentId);payload.put("index_version",c.indexVersion);
      payload.put("chunk_id",c.id);payload.put("chunk_index",c.chunkIndex);payload.put("content_hash",c.contentHash);
      payload.put("file_name",document.name);payload.put("embedding_model",embeddingModel);payload.put("model_key",modelKey);
      payload.put("created_at",document.createdAt.toString());payload.put("updated_at",now);
      if(c.pageNumber!=null) payload.put("page_number",c.pageNumber);
      if(c.section!=null) payload.put("section",c.section);
      points.add(Map.of("id",c.id,"vector",vectors.get(i),"payload",payload));
    }
    var result=request("PUT",name+"/points?wait=true",Map.of("points",points));
    if(!"completed".equals(result.path("status").asText())) throw unavailable("Qdrant 未确认向量写入完成");
  }
  private Object eq(String field,Object value) { return Map.of("key",field,"match",Map.of("value",value)); }
  public void remove(Cleanup row) {
    var must=List.of(eq("user_id",row.userId()),eq("knowledge_base_id",row.knowledgeBaseId()),eq("document_id",row.documentId()),eq("index_version",row.indexVersion()));
    var result=request("POST",row.collectionName()+"/points/delete?wait=true",Map.of("filter",Map.of("must",must)),404);
    if(result!=null && !"completed".equals(result.path("status").asText())) throw unavailable("Qdrant 未确认向量删除完成");
  }
  public long count(KnowledgeDocument d) {
    return count(d.collectionName,d);
  }
  public long count(String collection,KnowledgeDocument d) {
    var must=List.of(eq("user_id",d.userId),eq("knowledge_base_id",d.knowledgeBaseId),eq("document_id",d.id),eq("index_version",d.indexVersion));
    var result=request("POST",collection+"/points/count",Map.of("filter",Map.of("must",must),"exact",true));
    if(!result.path("count").isIntegralNumber()) throw unavailable("Qdrant 未返回有效的索引点数");
    return result.path("count").asLong();
  }
  public Map<String,Double> query(String name,long user,String base,List<String> docs,float[] vector,int limit,Double threshold,Integer page,String section) {
    var must=new ArrayList<>(List.of(eq("user_id",user),eq("knowledge_base_id",base)));
    if(page!=null) must.add(eq("page_number",page));
    if(section!=null) must.add(eq("section",section));
    if(!docs.isEmpty()) must.add(Map.of("key","document_id","match",Map.of("any",docs)));
    var body=new HashMap<String,Object>();body.put("query",vector);body.put("filter",Map.of("must",must));body.put("limit",limit);
    if(threshold!=null) body.put("score_threshold",threshold);
    var points=request("POST",name+"/points/query",body).path("points");
    if(!points.isArray()) throw unavailable("Qdrant 未返回有效的检索结果");
    var result=new LinkedHashMap<String,Double>();
    for(var point:points) {
      double score=point.path("score").asDouble(Double.NaN);
      if(!Double.isFinite(score) || !point.path("id").isTextual()) throw unavailable("Qdrant 返回了无效的检索分数或标识");
      result.put(point.path("id").asText(),score);
    }
    return result;
  }
}
