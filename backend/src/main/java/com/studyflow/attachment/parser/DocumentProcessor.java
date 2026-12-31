package com.studyflow.attachment.parser;

import com.studyflow.common.ApiException;
import org.springframework.stereotype.Component;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

@Component
public class DocumentProcessor {
  private final java.util.concurrent.Semaphore pages=new java.util.concurrent.Semaphore(1);
  public record Result(List<String> chunks,String notice) {}
  public Result parse(Path file,String extension) throws Exception {
    return run(file,extension,null,output->{
      String body=Files.readString(output);
      var chunks=new ArrayList<String>();
      for(int i=0;i<body.length();) {
        int end=Math.min(i+1200,body.length());
        if(end<body.length() && Character.isHighSurrogate(body.charAt(end-1))) end--;
        chunks.add(body.substring(i,end));i=end;
      }
      String warning=Set.of("pdf","doc","docx","xls","xlsx","ppt","pptx").contains(extension)?"仅提取文字，扫描页、图表、公式和排版可能缺失。":"";
      if(body.length()>=DocumentText.LIMIT) warning+="已截取前 100 万字符。";
      return new Result(chunks,warning);
    });
  }
  public int pdfPageCount(Path file) throws Exception {
    return run(file,"pdf",0,output->Integer.parseInt(Files.readString(output)));
  }
  public byte[] page(Path file,int page) {
    if(page<1 || page>10000) throw ApiException.invalid("请输入有效页码");
    if(!pages.tryAcquire()) throw ApiException.invalid("正在渲染其他页面，请稍后重试");
    try { return run(file,"pdf",page,Files::readAllBytes); }
    catch(ApiException e) {throw e;}
    catch(Exception ex) {throw ApiException.invalid("无法提取该页，请尝试上传截图",ex);}
    finally {pages.release();}
  }
  private interface Read<T> { T read(Path path) throws Exception; }
  private <T> T run(Path file,String extension,Integer page,Read<T> read) throws Exception {
    var output=Files.createTempFile(file.getParent(),"extract-",".tmp");
    Process child=null;
    try {
      String cp=System.getProperty("java.class.path");
      String worker=DocumentWorker.class.getName();
      boolean boot=DocumentWorker.class.getResource("DocumentWorker.class").toString().contains("BOOT-INF");
      var builder=new ProcessBuilder(Path.of(System.getProperty("java.home"),"bin","java").toString(),"-Xmx256m","-Djava.awt.headless=true",
          "-Dloader.main="+worker,"-cp",cp,boot?"org.springframework.boot.loader.launch.PropertiesLauncher":worker,
          file.toString(),extension,output.toString());
      if(page!=null) builder.command().add(page.toString());
      builder.environment().keySet().removeIf(k->!Set.of("SYSTEMROOT","TEMP","TMP","WINDIR","LANG").contains(k.toUpperCase(Locale.ROOT)));
      child=builder.redirectError(ProcessBuilder.Redirect.DISCARD).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
      if(!child.waitFor(40,TimeUnit.SECONDS)) throw ApiException.invalid("文档解析超时，请拆分后重试");
      if(child.exitValue()==3) throw ApiException.invalid("没有可提取的文字，未自动执行 OCR。扫描件可按页添加图片并选择视觉模型");
      if(child.exitValue()==4) throw ApiException.invalid("页面不存在或文档限制提取");
      if(child.exitValue()==5) throw ApiException.invalid("PDF 已加密，请先解密再上传");
      if(child.exitValue()==6) throw ApiException.invalid("PDF 损坏或无法读取，请重新导出再上传");
      if(child.exitValue()!=0) throw ApiException.invalid("解析失败，请检查格式、加密、UTF-8 编码或拆分文件");
      return read.read(output);
    } finally {
      if(child!=null && child.isAlive()) child.destroyForcibly();
      Files.deleteIfExists(output);
    }
  }
}
