package com.studyflow.chat.client;

import com.studyflow.chat.dto.ChatTools.Evidence;
import com.studyflow.chat.entity.ChatToolSettings;
import com.studyflow.chat.service.WebSearch;
import com.studyflow.model.client.AiHttpTransport;
import com.studyflow.model.client.CallControl;
import com.studyflow.model.entity.AiProvider;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class SearxngSearch implements WebSearch {
  private final AiHttpTransport http;
  private final String endpoint;

  public SearxngSearch(AiHttpTransport http,@Value("${studyflow.search.searxng-base:}") String base){
    this.http=http;this.endpoint=base.strip().replaceAll("/+$", "");
  }
  public String type(){return "searxng";}
  public String baseUrl(){return endpoint;}
  public boolean requiresKey(){return false;}
  public String validateBase(String base){return http.validateSearchBase(base,endpoint);}
  public List<Evidence> search(ChatToolSettings s,String query,CallControl control){
    var provider=new AiProvider(type()+":"+s.baseUrl,s.userId,"SearXNG","search",s.baseUrl,s.encryptedKey,"search",true,s.timeoutMs,null,null,Map.of(),null);
    var params=new HashMap<>(Map.of("q",query,"format","json","language",s.language,"safesearch",Integer.toString(s.safeSearch)));
    if(!"all".equals(s.timeRange))params.put("time_range",s.timeRange);
    return SearchResults.normalize(http.search(provider,endpoint,null,params,control),s.resultCount,false,control);
  }
}
