package com.studyflow.model.adapter;

import com.studyflow.model.client.*;
import com.studyflow.model.entity.AiProvider;
import com.studyflow.model.enums.ModelProtocolEnum;
import org.apache.hc.client5.http.entity.mime.MultipartEntityBuilder;
import org.apache.hc.core5.http.ContentType;
import org.springframework.stereotype.Component;
import java.nio.file.Path;

@Component
public class TranscriptionAdapter {
  private final AiHttpTransport transport;
  public TranscriptionAdapter(AiHttpTransport transport) { this.transport=transport; }
  public String transcribe(AiProvider provider,String model,Path path,String mime,String extension) {
    return transcribe(provider,model,path,mime,extension,null);
  }
  public String transcribe(AiProvider provider,String model,Path path,String mime,String extension,String language) {
    var builder=MultipartEntityBuilder.create().addTextBody("model",model);
    if(language!=null) {
      builder.addTextBody("response_format","json").addTextBody("temperature","0");
      if(!language.equals("auto")) builder.addTextBody("language",language);
    }
    var body=builder
        .addBinaryBody("file",path.toFile(),ContentType.create(mime),"audio."+extension).build();
    var control=new CallControl().metadata(model,null);
    return transport.execute(provider,ModelProtocolEnum.OPENAI_AUDIO_TRANSCRIPTIONS.path,body,control,in->{
      var root=transport.readJson(in);
      control.usage(root);
      var value=root.path("text");
      if(!value.isTextual() || value.asText().isBlank()) throw new UpstreamException(null,"INVALID_TRANSCRIPT","上游没有返回有效转录文本");
      return value.asText();
    });
  }
}
