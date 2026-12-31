package com.studyflow.chat.client;

import com.studyflow.chat.dto.ChatTools.*;
import com.studyflow.chat.entity.ChatToolSettings;
import com.studyflow.chat.service.WebSearch;
import com.studyflow.model.client.*;
import com.studyflow.model.entity.AiProvider;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class TavilySearch implements WebSearch {
  private final AiHttpTransport http;
  private final String endpoint;
  public TavilySearch(AiHttpTransport http,@Value("${studyflow.search.tavily-base:https://api.tavily.com}") String base){
    this.http=http;endpoint=base.replaceAll("/+$","");
  }
  public String type(){return "tavily";}
  public String baseUrl(){return endpoint;}
  public boolean requiresKey(){return true;}
  public String validateBase(String base){return http.validateSearchBase(base,endpoint);}
  public List<Evidence> search(ChatToolSettings s,String query,CallControl control){
    var provider=new AiProvider(type()+":"+s.baseUrl,s.userId,"Tavily","search",s.baseUrl,s.encryptedKey,"search",true,s.timeoutMs,null,null,Map.of(),null);
    Map<String,Object> body=new HashMap<>(Map.of("query",query,"max_results",s.resultCount,"search_depth",s.searchDepth,
        "include_answer",false,"include_raw_content",false));
    if(!"all".equals(s.timeRange))body.put("time_range",s.timeRange);
    return SearchResults.normalize(http.search(provider,endpoint,body,Map.of(),control),s.resultCount,true,control);
  }
}
