package com.studyflow.model.adapter;

import com.fasterxml.jackson.databind.JsonNode;
import com.studyflow.common.ApiException;
import com.studyflow.model.client.*;
import com.studyflow.model.entity.*;
import com.studyflow.model.enums.ModelProtocolEnum;
import com.studyflow.model.repository.ModelRepository;
import com.studyflow.model.router.ModelRequestRouter;
import org.springframework.stereotype.Component;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.Semaphore;

@Component
public class RetrievalAdapter {
  private final ModelRepository models;
  private final ModelRequestRouter router;
  private final AiHttpTransport http;
  private final Semaphore permits=new Semaphore(4);
  public RetrievalAdapter(ModelRepository models,ModelRequestRouter router,AiHttpTransport http) {
    this.models=models;this.router=router;this.http=http;
  }
  public record Target(AiProvider provider,String model,String key,Integer window) {}
  public Target target(long user,String id,ModelProtocolEnum protocol) {
    var m=models.model(user,id);
    var p=router.route(models.provider(user,m.providerId()),m,protocol);
    String identity=String.join("\n",p.baseUrl(),Objects.toString(p.endpointOverride(),protocol.path),m.modelId());
    try {
      String key=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(identity.getBytes(StandardCharsets.UTF_8)));
      return new Target(p.route(p.endpointType(),Math.min(60000,p.timeoutMs()),p.endpointOverride()),m.modelId(),key,m.contextWindow());
    } catch(java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
  }
  private JsonNode post(Target t,String path,Object data,CallControl control) {
    if(!permits.tryAcquire()) throw new ApiException(429,"VECTOR_LIMIT","向量或重排请求繁忙，请稍后重试");
    try {
      try { return http.execute(t.provider,path,data,control,http::readJson); }
      catch(UpstreamException ex) {
        if(!Arrays.asList(502,503,504).contains(control.httpStatus())) throw ex;
        try { Thread.sleep(350); } catch(InterruptedException interrupted) {Thread.currentThread().interrupt();throw ex;}
        return http.execute(t.provider,path,data,control,http::readJson);
      }
    }
    finally { permits.release(); }
  }
  private static ApiException invalid() { return new UpstreamException(null,"BAD_VECTOR_RESPONSE","向量或重排响应缺失、重复、维度不一致或数值无效"); }
  public List<float[]> embed(Target t,List<String> input,CallControl control) {
    if(input.isEmpty() || input.size()>16) throw ApiException.invalid("向量批次大小不正确");
    var root=post(t,"embeddings",Map.of("model",t.model,"input",input),control);
    if(root==null || !root.path("data").isArray() || root.path("data").size()!=input.size()) throw invalid();
    var result=new float[input.size()][];
    int dimension=0;
    for(var item:root.path("data")) {
      var values=item.path("embedding");int i=item.path("index").asInt(-1);
      if(i<0 || i>=result.length || result[i]!=null || !values.isArray() || values.isEmpty() || values.size()>8192 || dimension!=0 && dimension!=values.size()) throw invalid();
      dimension=values.size();float[] v=new float[dimension];boolean nonzero=false;
      for(int j=0;j<dimension;j++) {
        v[j]=values.get(j).floatValue();
        if(!values.get(j).isNumber() || !Float.isFinite(v[j])) throw invalid();
        nonzero|=v[j]!=0;
      }
      if(!nonzero) throw invalid();result[i]=v;
    }
    return Arrays.asList(result);
  }
  public double[] rerank(Target t,String query,List<String> texts,CallControl control) {
    var root=post(t,"rerank",Map.of("model",t.model,"query",query,"documents",texts,"top_n",texts.size()),control);
    if(root==null || !root.path("results").isArray() || root.path("results").size()!=texts.size()) throw invalid();
    double[] scores=new double[texts.size()];Arrays.fill(scores,Double.NaN);
    for(var item:root.path("results")) {
      int i=item.path("index").asInt(-1);double score=item.path("relevance_score").asDouble(Double.NaN);
      if(i<0 || i>=scores.length || Double.isFinite(scores[i]) || !Double.isFinite(score)) throw invalid();
      scores[i]=score;
    }
    return scores;
  }
}
