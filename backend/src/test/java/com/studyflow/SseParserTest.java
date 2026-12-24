package com.studyflow;

import com.studyflow.model.client.SseParser;
import org.junit.jupiter.api.Test;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class SseParserTest {
  @Test void handlesOneByteUtf8ChunksCommentsCrLfAndMultilineData() throws Exception {
    byte[] bytes="\ufeff: ping\r\nevent: delta\r\ndata: 你好\r\ndata: 世界\r\n\r\nevent: done\ndata: [DONE]\n\n".getBytes(StandardCharsets.UTF_8);
    var source=new ByteArrayInputStream(bytes) { @Override public synchronized int read(byte[] b,int offset,int length) { return super.read(b,offset,Math.min(length,1)); } };
    List<String> values=new ArrayList<>();SseParser.parse(source,(event,data)->values.add(event+":"+data));
    assertEquals(List.of("delta:你好\n世界","done:[DONE]"),values);
  }
  @Test void ignoresUnterminatedEventsAndBoundsFrames() throws Exception {
    List<String> values=new ArrayList<>();SseParser.parse(new ByteArrayInputStream("data: incomplete".getBytes(StandardCharsets.UTF_8)),(event,data)->values.add(data));assertTrue(values.isEmpty());
    assertThrows(IOException.class,()->SseParser.parse(new ByteArrayInputStream(("data: "+"x".repeat(1048577)).getBytes(StandardCharsets.UTF_8)),(event,data)->{}));
  }
}
