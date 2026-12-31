package com.studyflow.ocr;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.common.ApiException;
import com.studyflow.model.client.CallControl;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Team PP-OCRv6 adapter. Neither model credentials nor user-supplied URLs enter this transport. */
@Component
class LocalOcrClient {
  static final String ID="pp-ocrv6-small", NAME="PP-OCRv6 Small", PROFILE="LOCAL", PROVIDER="服务器本地";
  static final Set<String> MODES=Set.of("GENERAL","HANDWRITING");
  private final ObjectMapper json;
  private final int port;
  final String revision;

  LocalOcrClient(ObjectMapper json,@Value("${studyflow.ocr.local-port:${OCR_PORT:8765}}") int port) {
    if(port<0||port>65535)throw new IllegalArgumentException("Invalid OCR_PORT");
    this.json=json;
    this.port=port;
    revision=UUID.nameUUIDFromBytes((ID+":v1:"+port).getBytes(StandardCharsets.UTF_8)).toString();
  }

  OcrService.Engine engine(OcrService.Proof proof,String status,Object latest) {
    boolean ready=false;
    if(port!=0)try {
      var health=request("/health",null,1200,new CallControl());
      ready=ID.equals(health.path("engine").asText())&&health.path("selfTest").asBoolean(false);
    } catch(ApiException ignored) {
      // Optional service: a failed health check must not block remote engines.
    }
    String reason=port==0?"本地引擎已由管理员停用":"本地引擎未启动或自检未通过，请启动 ocr-service（端口 "+port+"）后重新检测";
    return new OcrService.Engine(ID,ID,NAME,"LOCAL",ready,false,MODES,Set.of("zh-en"),proof.languages(),List.of(),
        ready?null:reason,PROFILE,latest,PROVIDER,ready?status:"UNAVAILABLE",proof.states(),revision,
        proof.latest()==null?null:proof.latest().errorMessage());
  }

  void validate(String version,String mode,String language,List<String> options,Double ratio) {
    if(port==0||!revision.equals(version))throw new ApiException(409,"OCR_ROUTE_CHANGED","本地引擎配置已变更，请重新检测");
    if(!MODES.contains(mode)||!"zh-en".equals(language)||!options.isEmpty())
      throw ApiException.invalid("本地引擎仅支持通用文字和手写笔记的中英混合识别");
    if(ratio!=null&&(!Double.isFinite(ratio)||ratio<.05||ratio>.95))
      throw ApiException.invalid("分栏位置必须在 5% 到 95% 之间");
  }

  OcrRecognition.Output read(OcrRepository.Task task,OcrRepository.Image image,int timeout,CallControl control) {
    validate(task.revision(),task.mode(),task.language(),List.of(),task.splitRatio());
    String path="/recognize?handwriting="+"HANDWRITING".equals(task.mode())
        +(task.splitRatio()==null?"":"&split_ratio="+task.splitRatio());
    var data=request(path,image.bytes(),timeout,control);
    String text=OcrRecognition.string(data.path("originalText"),96000);
    if(text.isBlank())throw new ApiException(422,"OCR_NO_TEXT","未检测到文字，请检查方向、清晰度或分栏位置");
    int width=data.path("imageWidth").asInt(),height=data.path("imageHeight").asInt();
    var blocks=data.path("blocks");
    if(!blocks.isArray()||blocks.isEmpty()||blocks.size()>2048||
        !(task.fileId()==null ? width==OcrRecognition.PROBE_WIDTH&&height==OcrRecognition.PROBE_HEIGHT :
          width==task.width()&&height==task.height()||width==task.height()&&height==task.width()))
      throw invalid();
    var result=json.createObjectNode().put("originalText",text).put("wordCount",text.codePointCount(0,text.length()))
        .put("imageWidth",width).put("imageHeight",height).put("confidence",number(data.path("confidence"),1));
    var lines=result.putArray("blocks");
    for(var block:blocks) {
      int index=lines.size();
      var line=lines.addObject().put("id",Integer.toString(index))
          .put("text",OcrRecognition.string(block.path("text"),96000)).put("confidence",number(block.path("confidence"),1));
      if(block.path("needsReview").asBoolean())line.put("needsReview",true);
      var points=block.path("polygon");
      if(!points.isArray()||points.size()!=4)throw invalid();
      var polygon=line.putArray("polygon");
      for(var p:points)polygon.addObject().put("x",number(p.path("x"),width)).put("y",number(p.path("y"),height));
    }
    return new OcrRecognition.Output(text,result,json.createObjectNode());
  }

  private static double number(JsonNode node,int max) {
    double n=node.asDouble();
    if(!node.isNumber()||!Double.isFinite(n)||n<0||n>max)throw invalid();
    return n;
  }
  private static ApiException invalid() { return OcrRecognition.badOutput("本地引擎未返回有效的文字框及置信度"); }

  private JsonNode request(String path,byte[] image,int timeout,CallControl control) {
    try {
      var url=URI.create("http://127.0.0.1:"+port+path).toURL();
      var c=(HttpURLConnection)url.openConnection(Proxy.NO_PROXY);
      c.setInstanceFollowRedirects(false);
      c.setConnectTimeout(Math.min(timeout,1000));
      c.setReadTimeout(timeout);
      control.bind(c::disconnect);
      try {
        control.check();
        if(image!=null) {
          c.setDoOutput(true);
          c.setFixedLengthStreamingMode(image.length);
          c.setRequestProperty("Content-Type","application/octet-stream");
          try(var out=c.getOutputStream()) { out.write(image); }
        }
        switch(c.getResponseCode()) {
          case 200 -> { }
          case 429 -> throw new ApiException(429,"OCR_BUSY","本地引擎繁忙，请稍后重试");
          case 400,413,415,422 -> throw ApiException.invalid("请检查图片格式、尺寸、文字数量或分栏位置");
          default -> throw new ApiException(502,"OCR_LOCAL_FAILED","本地识别失败，请检查推理服务控制台");
        }
        try(var in=c.getInputStream()) {
          int limit=image==null?4096:2*1024*1024;
          byte[] bytes=in.readNBytes(limit+1);
          if(bytes.length>limit)throw invalid();
          var data=json.readTree(bytes);
          if(data==null||!data.isObject())throw invalid();
          return data;
        }
      } finally { c.disconnect(); }
    } catch(IOException e) {
      control.check();
      throw new ApiException(503,"OCR_OFFLINE","本地识别服务连接失败或超时，请启动 ocr-service 后重试");
    }
  }
}
