package com.studyflow.model.adapter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.model.client.AiModelClient.ChatInput;
import java.util.*;

/** The only request fields safe to persist as reasoning evidence. */
public final class ReasoningParameters {
  private ReasoningParameters() {}
  private static final ObjectMapper JSON=new ObjectMapper();
  public static Map<String,Object> of(ChatInput input,String protocol){
    String effort=input.effort(),mapping=input.reasoningParameter();
    Map<String,Object> result=new LinkedHashMap<>();
    if("openai-responses".equals(protocol)){
      var reasoning=new LinkedHashMap<String,String>();
      if(effort!=null&&"RESPONSES_REASONING_EFFORT".equals(mapping))reasoning.put("effort",effort);
      if(input.summary()&&!"none".equals(effort))reasoning.put("summary","auto");
      if(!reasoning.isEmpty())result.put("reasoning",reasoning);
    }else if("openai-chat-completions".equals(protocol)&&effort!=null){
      if("CHAT_REASONING_EFFORT".equals(mapping))result.put("reasoning_effort",effort);
      if("DEEPSEEK_THINKING".equals(mapping)){
        boolean off="none".equals(effort);
        result.put("thinking",Map.of("type",off?"disabled":"enabled"));
        if(!off)result.put("reasoning_effort",switch(effort){case "xhigh"->"max";case "medium"->"high";default->effort;});
      }
    }
    return result;
  }
  public static String logValue(Map<String,Object> fields){
    if(fields.isEmpty())return "default";
    var parts=new StringJoiner("+");
    fields.forEach((key,value)->{
      if(value instanceof Map<?,?> nested)nested.forEach((name,item)->parts.add(key+"."+name+":"+item));
      else parts.add(key+":"+value);
    });
    return parts.toString();
  }
  public static String json(ChatInput input,String protocol){
    try{return JSON.writeValueAsString(of(input,protocol));}
    catch(com.fasterxml.jackson.core.JsonProcessingException e){throw new IllegalStateException(e);}
  }
}
