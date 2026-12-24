package com.studyflow.model.client;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.function.BiConsumer;

/** UTF-8 reader handles fragmented bytes, CRLF, comments, blank lines and multi-line data. */
public final class SseParser {
  private SseParser() {}
  public static void parse(InputStream input, BiConsumer<String,String> consumer) throws IOException {
    var reader = new BufferedReader(new InputStreamReader(input,StandardCharsets.UTF_8));
    StringBuilder line = new StringBuilder(), data = new StringBuilder();
    String event = "message";
    boolean first = true;
    for (int ch; (ch=reader.read())!=-1;) {
      if (first && ch==0xfeff) { first=false; continue; } first=false;
      if (ch=='\r') { reader.mark(1); if(reader.read()!='\n') reader.reset(); ch='\n'; }
      if (ch!='\n') { line.append((char)ch); if(line.length()>1048576) throw new IOException("SSE frame too large"); continue; }
      String text=line.toString(); line.setLength(0);
      if(text.isEmpty()) { if(!data.isEmpty()) { consumer.accept(event,data.substring(0,data.length()-1)); data.setLength(0); } event="message"; }
      else if(text.startsWith("data:")) { data.append(text.substring(5).replaceFirst("^ ","")).append('\n'); if(data.length()>1048576) throw new IOException("SSE event too large"); }
      else if(text.startsWith("event:")) event=text.substring(6).trim();
    }
    // An incomplete event at EOF is not silently accepted as a completed response.
  }
}
