package com.studyflow.learning;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.*;
import com.studyflow.common.ApiException;
import com.studyflow.logging.Events;
import com.studyflow.model.client.AiModelClient.*;
import com.studyflow.model.client.CallControl;
import com.studyflow.model.service.ModelService;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
class LearningModel {
  private final ModelService models;
  private final ObjectMapper json;
  LearningModel(ModelService models,ObjectMapper json) {this.models=models;this.json=json;}

  JsonNode classify(long user,String prompt,Object data) {
    return classify(user,prompt,data,null);
  }
  JsonNode classify(long user,String prompt,Object data,LearningContextService.ModelSnapshot snapshot) {
    try {
      String result=generate(user,prompt,json.writeValueAsString(data),2048,true,snapshot);
      return json.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
          .readTree(result.replaceFirst("^```(?:json)?\\s*","").replaceFirst("```$",""));
    } catch(JsonProcessingException e) {throw ApiException.invalid("模型返回的分类格式无效",e);}
  }

  String generate(long user,String prompt,String data,int limit) {
    return generate(user,prompt,data,limit,false,null);
  }
  private String generate(long user,String prompt,String data,int limit,boolean structured,LearningContextService.ModelSnapshot snapshot) {
    long start=System.nanoTime();
    try {
      var model=snapshot==null?models.available(user,null):snapshot.model();
      var provider=snapshot==null?models.chatProvider(user,model):snapshot.provider();
      provider=provider.route(provider.endpointType(),Math.min(30_000,provider.timeoutMs()),provider.endpointOverride());
      int tokens=Math.min(limit,Objects.requireNonNullElse(model.maxOutputTokens(),limit));
      int budget=Objects.requireNonNullElse(model.contextWindow(),16384)-tokens-128-prompt.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
      if(data.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>budget) {
        if(structured || budget<512) throw ApiException.invalid("辅助模型上下文不足");
        data=data.substring(0,Math.min(data.length(),budget/4))+"\n（仅提供部分原文）";
      }
      var input=new ChatInput(model.modelId(),List.of(new Turn("system",prompt),new Turn("user",data)),
          model.temperature(),model.topP(),tokens,List.of(),model.routing().reasoningEfforts().contains("none")?"none":null,
          false,model.routing().reasoningParameter());
      var out=new StringBuilder();
      models.stream(model,provider,input,new CallControl(),chunk->{
        if(chunk.content()!=null) out.append(chunk.content());
        if(out.length()>15000) throw ApiException.invalid("辅助模型返回过长");
      });
      if(out.toString().isBlank()) throw ApiException.invalid("辅助模型未返回内容");
      Events.info("learning","model_completed","ms",Events.ms(start));
      return out.toString().strip();
    } catch(RuntimeException ex) {
      Events.warn("learning","model_unavailable",ex,"ms",Events.ms(start));
      throw new ApiException(503,"LEARNING_MODEL_UNAVAILABLE","请检查默认文本模型、连接和上下文长度",ex);
    }
  }
}
