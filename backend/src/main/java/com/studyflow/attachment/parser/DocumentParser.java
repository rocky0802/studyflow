package com.studyflow.attachment.parser;

import java.nio.file.Path;

interface DocumentParser {
  void extract(Path file,String extension,DocumentText text) throws Exception;
}

final class DocumentText {
  static final int LIMIT=1_000_000;
  private final StringBuilder body=new StringBuilder();
  void line(String value) {
    if(value==null || full()) return;
    int end=Math.min(value.length(),LIMIT-body.length());
    if(end>0 && Character.isHighSurrogate(value.charAt(end-1))) end--;
    body.append(value,0,end);
    if(!full()) body.append('\n');
  }
  boolean full() { return body.length()>=LIMIT; }
  @Override public String toString() { return body.toString(); }
}
