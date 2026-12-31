package com.studyflow.chat.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.studyflow.chat.dto.ChatTools.*;
import com.studyflow.model.client.CallControl;
import com.studyflow.model.client.UpstreamException;
import java.net.URI;
import java.util.*;

final class SearchResults {
  private SearchResults(){}

  static List<Evidence> normalize(JsonNode root,int count,boolean tavily,CallControl control){
    if(root==null||!root.path("results").isArray())
      throw new UpstreamException(control.httpStatus(),"INVALID_SEARCH_RESPONSE","搜索服务响应不包含有效的结果列表");
    var results=new LinkedHashMap<String,Evidence>();
    for(var row:root.path("results")){
      if(results.size()>=count)break;
      String url=row.path("url").asText("").split("#",2)[0];
      if(url.length()>1500||(tavily&&row.path("score").asDouble(1)<0.1))continue;
      URI uri;
      try{uri=URI.create(url).normalize();}catch(IllegalArgumentException ex){continue;}
      String host=uri.getHost();
      if(host==null||!host.matches("(?i)[a-z0-9.-]+\\.[a-z]{2,}")||host.matches("(?i).*\\.(localhost|local|internal|lan|test|invalid|onion|home)")||
          uri.getUserInfo()!=null||!("https".equals(uri.getScheme())||"http".equals(uri.getScheme())))continue;
      String title=plain(row.path("title").asText(""),160),text=plain(row.path("content").asText(""),900);
      String published=plain(row.path(tavily?"published_date":"publishedDate").asText(""),80);
      if(!title.isBlank()&&!text.isBlank()){
        String key=uri.getScheme()+"://"+host.toLowerCase(Locale.ROOT)+(uri.getPort()==-1||uri.getPort()==("https".equals(uri.getScheme())?443:80)?"":":"+uri.getPort())+
            (uri.getRawPath().isEmpty()?"/":uri.getRawPath())+(uri.getRawQuery()==null?"":"?"+uri.getRawQuery());
        results.putIfAbsent(key,new Evidence(new Source(title,uri.toString(),host,text,published.isBlank()?null:published),text));
      }
    }
    return List.copyOf(results.values());
  }

  private static String plain(String value,int limit){
    String text=value.replaceAll("<[^>]{0,512}>"," ").replaceAll("[\\p{Cntrl}\\p{Cf}\\s]+"," ").strip();
    return text.substring(0,text.offsetByCodePoints(0,Math.min(limit,text.codePointCount(0,text.length()))));
  }
}
