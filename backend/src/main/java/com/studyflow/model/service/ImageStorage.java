package com.studyflow.model.service;

import com.studyflow.common.*;
import com.studyflow.model.adapter.ImageAdapter.*;
import com.studyflow.model.vo.ImageGenerationResultVO.ImageFile;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import java.io.*;
import java.nio.file.*;
import java.util.UUID;

@Service
public class ImageStorage {
  private final Path root;
  public ImageStorage(@Value("${studyflow.ai.image-directory:./data/ai-images}") String path) {
    root=Path.of(path).toAbsolutePath().normalize();
  }
  public Upload upload(MultipartFile file) {
    if(file.isEmpty() || file.getSize()>5*1024*1024) throw ApiException.invalid("每张参考图或遮罩应在 5MB 以内");
    try {
      byte[] bytes=file.getBytes();
      var decoded=ImageDecoder.read(new ByteArrayInputStream(bytes));
      if(!decoded.mime().equalsIgnoreCase(file.getContentType())) throw ApiException.invalid("图片类型与内容不符");
      var image=decoded.image();
      return new Upload(bytes,decoded.mime(),image.getWidth(),image.getHeight(),image.getColorModel().hasAlpha());
    } catch(IOException e) { throw ImageDecoder.invalid(); }
  }
  private Path path(long user,String id) { return root.resolve(Long.toString(user)).resolve(UUID.fromString(id).toString()); }
  public ImageFile save(long user,String task,Picture picture) {
    String id=UUID.randomUUID().toString();
    var file=path(user,id);
    ImageDecoder.Decoded decoded;
    try { decoded=ImageDecoder.read(new ByteArrayInputStream(picture.bytes())); }
    catch(ApiException ex) { throw new ApiException(502,"INVALID_IMAGE_RESPONSE","图片格式或尺寸不符合要求",ex); }
    try {
      Files.createDirectories(file.getParent());
      Files.write(file,picture.bytes(),StandardOpenOption.CREATE_NEW);
    } catch(IOException ex) {
      remove(user,id);
      throw new ApiException(503,"IMAGE_STORAGE_FAILED","无法保存生成图片",ex);
    }
    return new ImageFile(id,"/ai/images/files/"+task+"/"+id,decoded.mime(),decoded.image().getWidth(),decoded.image().getHeight(),picture.revisedPrompt());
  }
  public FileSystemResource read(long user,String id) {
    Path file=path(user,id);
    if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)) throw ApiException.missing();
    return new FileSystemResource(file);
  }
  public void remove(long user,String id) {
    try { Files.deleteIfExists(path(user,id)); }
    catch(IOException ex) { com.studyflow.logging.Events.warn("image","cleanup_failed",ex); }
  }
}
