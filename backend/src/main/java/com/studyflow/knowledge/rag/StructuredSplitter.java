package com.studyflow.knowledge.rag;

import com.studyflow.common.ApiException;
import com.studyflow.knowledge.entity.*;
import java.util.*;
import java.util.regex.Pattern;

/** Windows use Unicode code points; tokenEstimate is a conservative UTF-8 byte budget. */
public final class StructuredSplitter {
  private static final Pattern PAGE=Pattern.compile("^\\[(?:第 (\\d+) 页|幻灯片 (\\d+))]$");
  private static final Set<String> CODE=Set.of("java","py","js","ts","css","sql","cpp","c","go","yaml","yml");
  // Lexical units, not a provider's billing tokenizer. Bound unbroken identifiers too.
  private static final Pattern TOKEN=Pattern.compile("(?U)[\\p{IsHan}]|[\\p{L}\\p{N}_&&[^\\p{IsHan}]]{1,16}|\\S");
  private final KnowledgeDocument doc;
  private final int size,overlap;
  private final boolean structure,lexical;
  private final List<KnowledgeChunk> chunks=new ArrayList<>();
  private final StringBuilder block=new StringBuilder();
  private String section;
  private Integer page;
  public StructuredSplitter(KnowledgeBase base,KnowledgeDocument doc) {
    this.doc=doc;size=base.chunkSize;overlap=base.chunkOverlap;structure=base.splitStrategy.equals("STRUCTURE");
    lexical="TOKEN".equals(base.splitStrategy);
  }
  public List<KnowledgeChunk> split(String text) {
    boolean code=CODE.contains(doc.fileType),fence=false;int lineNo=0;
    for(var it=text.lines().iterator();it.hasNext();) {
      String line=it.next();lineNo++;var marker=PAGE.matcher(line);
      if(marker.matches() && (doc.fileType.equals("pdf") && marker.group(1)!=null || doc.fileType.startsWith("ppt") && marker.group(2)!=null)) {
        flush();page=Integer.valueOf(marker.group(doc.fileType.equals("pdf")?1:2));section=null;continue;
      }
      if(!code && !fence && (line.matches("^#{1,6}\\s+.+") || line.startsWith("[工作表 ") || line.matches("^第[一二三四五六七八九十0-9]+[章节].{0,120}"))) {
        flush();section=new String(line.codePoints().limit(200).toArray(),0,Math.min(200,line.codePointCount(0,line.length())));
      }
      if(line.startsWith("```")) { if(!fence && structure) flush();fence=!fence; }
      if(code) block.append(lineNo).append(": ");
      block.append(line).append('\n');
    }
    flush();if(chunks.isEmpty()) throw ApiException.invalid("未提取到有效文本");return chunks;
  }
  private void flush() {
    if(lexical) {
      var matcher=TOKEN.matcher(block);int start=0;
      int[] ends=new int[size];
      while(start<block.length()) {
        matcher.region(start,block.length());int count=0,first=-1;
        while(count<size && matcher.find()) {
          if(first<0) first=matcher.start();
          if(matcher.end()-first>15000) break;
          ends[count++]=matcher.end();
        }
        if(count==0) break;
        int end=count;
        if(count==size) for(int i=count-1;i>size*2/3;i--) {
          if(block.substring(ends[i-1],ends[i]).contains("\n")) {end=i;break;}
        }
        add(block.substring(first,ends[end-1]));
        start=ends[end-1];
        if(!matcher.region(start,block.length()).find()) break;
        if(end>overlap) start=ends[end-overlap-1];
      }
      block.setLength(0);return;
    }
    int[] data=block.codePoints().toArray();block.setLength(0);int start=0;
    while(start<data.length) {
      int end=Math.min(data.length,start+size);
      if(structure && end<data.length) {
        for(String stops:List.of("\n","。！？；.!?;"," ，,")) {
          int cut=end;while(cut>start+size*2/3 && stops.indexOf(data[cut-1])<0) cut--;
          if(cut>start+size*2/3) { end=cut;break; }
        }
      }
      var content=new String(data,start,end-start).strip();
      if(!content.isEmpty()) add(content);
      if(end==data.length) break;
      start=end-overlap;
      if(structure && data[end-1]=='\n') while(start<end && data[start-1]!='\n') start++;
    }
  }
  private void add(String content) {
        var c=new KnowledgeChunk();c.id=UUID.nameUUIDFromBytes((doc.id+":"+doc.indexVersion+":"+chunks.size()).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
        c.userId=doc.userId;c.knowledgeBaseId=doc.knowledgeBaseId;
        c.documentId=doc.id;c.indexVersion=doc.indexVersion;c.pageNumber=page;c.section=section;c.content=content;c.chunkIndex=chunks.size();
        byte[] bytes=content.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        c.tokenEstimate=bytes.length;var tokens=TOKEN.matcher(content);int count=0;
        while(tokens.find()) count++;
        c.tokenCount=count;
        try { c.contentHash=HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch(java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
        chunks.add(c);if(chunks.size()>5000) throw ApiException.invalid("超过 5000 个片段，请拆分资料或增大分块");
  }
}
