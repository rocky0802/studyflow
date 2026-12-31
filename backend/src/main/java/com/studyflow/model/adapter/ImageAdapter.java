package com.studyflow.model.adapter;

import com.studyflow.model.client.CallControl;
import com.studyflow.model.entity.AiProvider;
import com.studyflow.model.enums.ModelProtocolEnum;
import java.util.*;

public interface ImageAdapter {
  record Upload(byte[] bytes,String mime,int width,int height,boolean alpha) {}
  record Input(String model,String prompt,Map<String,Object> parameters,List<Upload> references,Upload mask) {}
  record Picture(byte[] bytes,String revisedPrompt) {}
  record Response(List<Picture> pictures,Map<String,Long> usage) {}
  boolean supports(ModelProtocolEnum protocol);
  Response generate(AiProvider provider,Input input,CallControl control);
}
