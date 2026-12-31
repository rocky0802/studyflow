package com.studyflow.model.service;

import com.studyflow.model.dto.ImageGenerationRequestDTO;
import com.studyflow.model.vo.ImageGenerationResultVO;
import org.springframework.web.multipart.MultipartFile;
import java.util.List;

public interface ImageService {
  ImageGenerationResultVO submitAttached(long user,ImageGenerationRequestDTO request,List<String> ids,String mask,String expectedHead);
  ImageGenerationResultVO submit(long user,ImageGenerationRequestDTO request,List<MultipartFile> references,MultipartFile mask);
  ImageGenerationResultVO get(long user,String id);
  ImageGenerationResultVO cancel(long user,String id);
  List<ImageGenerationResultVO> history(long user,String conversation);
  record Download(org.springframework.core.io.Resource resource,String mime) {}
  Download file(long user,String task,String id);
  void deleteConversation(long user,String conversation);
}
