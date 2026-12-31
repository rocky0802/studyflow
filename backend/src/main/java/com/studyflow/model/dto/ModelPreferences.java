package com.studyflow.model.dto;

public record ModelPreferences(String chat,String vision,String image,String embedding,String rerank,String asr,String ocr) {
  public String recognition(){return ocr==null?vision:ocr;}
}
