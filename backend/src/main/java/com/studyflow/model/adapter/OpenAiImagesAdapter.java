package com.studyflow.model.adapter;

import com.fasterxml.jackson.databind.*;
import com.studyflow.model.client.*;
import com.studyflow.model.entity.AiProvider;
import com.studyflow.model.enums.ModelProtocolEnum;
import org.apache.hc.client5.http.entity.mime.MultipartEntityBuilder;
import org.apache.hc.core5.http.ContentType;
import org.springframework.stereotype.Component;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Component
public class OpenAiImagesAdapter implements ImageAdapter {
  private static final int MAX_FILE=8*1024*1024;
  private final AiHttpTransport http;
  private final ObjectMapper json;
  public OpenAiImagesAdapter(AiHttpTransport http,ObjectMapper json) { this.http=http;this.json=json; }
  public boolean supports(ModelProtocolEnum protocol) { return protocol.image(); }

  public Response generate(AiProvider provider,Input in,CallControl control) {
    var protocol=ModelProtocolEnum.parse(provider.endpointType());
    Map<String,Object> fields=new LinkedHashMap<>(in.parameters());
    fields.put("model",in.model());fields.put("prompt",in.prompt());
    Object body=fields;
    if(protocol==ModelProtocolEnum.OPENAI_IMAGE_EDITS) {
      var form=MultipartEntityBuilder.create();
      fields.forEach((key,value)->form.addTextBody(key,value.toString(),ContentType.TEXT_PLAIN.withCharset(StandardCharsets.UTF_8)));
      int index=0;
      for(var file:in.references()) form.addBinaryBody(in.references().size()==1?"image":"image[]",file.bytes(),
          ContentType.create(file.mime()),"reference-"+(++index)+"."+file.mime().substring(6));
      if(in.mask()!=null) form.addBinaryBody("mask",in.mask().bytes(),ContentType.IMAGE_PNG,"mask.png");
      body=form.build();
    }
    int count=(int)fields.getOrDefault("n",1);
    JsonNode root=http.execute(provider,protocol.path,body,control.metadata(in.model(),null),stream->{
      int limit=count*11*1024*1024+65536;
      byte[] bytes=stream.readNBytes(limit+1);
      if(bytes.length>limit) throw new UpstreamException(null,"IMAGE_TOO_LARGE","图片响应超过大小上限");
      try { return json.readTree(bytes); } catch(java.io.IOException e) { var error=invalid();error.initCause(e);throw error; }
    });
    if(root==null) throw invalid();
    AiHttpTransport.throwIfQuota(root,200);
    if(root.hasNonNull("error")) throw new UpstreamException(200,"IMAGE_GENERATION_FAILED","上游图片生成失败，请检查模型和参数");
    var data=root.path("data");
    if(!data.isArray() || data.isEmpty() || data.size()>count) throw invalid();
    var pictures=new ArrayList<Picture>();
    for(var item:data) {
      control.check();
      byte[] bytes;
      if(item.path("b64_json").isTextual()) {
        String b64=item.get("b64_json").textValue();
        if(b64.length()>4*((MAX_FILE+2)/3)) throw invalid();
        try { bytes=Base64.getDecoder().decode(b64); } catch(IllegalArgumentException e) { var error=invalid();error.initCause(e);throw error; }
      } else if(item.path("url").isTextual() && item.get("url").textValue().length()<=8192) {
        bytes=http.download(item.get("url").textValue(),control,MAX_FILE);
      } else throw invalid();
      if(bytes.length==0 || bytes.length>MAX_FILE) throw invalid();
      String revised=item.path("revised_prompt").textValue();
      pictures.add(new Picture(bytes,revised==null?null:revised.substring(0,Math.min(revised.length(),2000))));
    }
    var usage=new HashMap<String,Long>();
    for(String key:List.of("input_tokens","output_tokens","total_tokens")) {
      var value=root.path("usage").path(key);
      if(value.isIntegralNumber() && value.canConvertToLong() && value.longValue()>=0) usage.put(key,value.longValue());
    }
    return new Response(pictures,usage);
  }
  private static UpstreamException invalid() { return new UpstreamException(null,"INVALID_IMAGE_RESPONSE","上游未返回有效的 Images 图片数据"); }
}
