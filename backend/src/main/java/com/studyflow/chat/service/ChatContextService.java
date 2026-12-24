package com.studyflow.chat.service;

import com.studyflow.chat.entity.ChatMessage;
import com.studyflow.common.ApiException;
import com.studyflow.model.client.AiModelClient.Turn;
import org.springframework.stereotype.Service;
import java.util.*;

@Service
public class ChatContextService {
  public List<Turn> build(String system,List<ChatMessage> history,int contextWindow,int outputTokens) {
    int budget=contextWindow-outputTokens-128;
    List<Turn> result=new ArrayList<>();
    if(system!=null&&!system.isBlank()) { result.add(new Turn("system",system));budget-=estimate(system)+8; }
    if(history.isEmpty()) throw ApiException.invalid("当前会话没有用户消息");
    ChatMessage latest=history.get(history.size()-1);
    if(!"user".equals(latest.role())) throw ApiException.invalid("上下文必须以用户消息结束");
    int cost=estimate(latest.content())+8;
    if(cost>budget) throw ApiException.invalid("最新消息与系统提示词超过模型上下文，请缩短内容或调整输出 Token");
    budget-=cost;
    LinkedList<Turn> recent=new LinkedList<>();recent.add(new Turn("user",latest.content()));
    // Retain complete user/assistant pairs, at most 12 rounds; never orphan assistant text.
    int pairs=0;
    for(int i=history.size()-2;i>=1&&pairs<12;i-=2) {
      ChatMessage assistant=history.get(i), user=history.get(i-1);
      if(!"assistant".equals(assistant.role())||!"user".equals(user.role())) break;
      if(!"completed".equals(assistant.status())||!"completed".equals(user.status())) continue;
      int pairCost=estimate(user.content())+estimate(assistant.content())+16;
      if(pairCost>budget) break;
      recent.addFirst(new Turn("assistant",assistant.content()));recent.addFirst(new Turn("user",user.content()));budget-=pairCost;pairs++;
    }
    result.addAll(recent);return result;
  }
  /** Conservative UTF-8 byte estimate, used only for budgeting; never reported as actual usage. */
  public int estimate(String text) { return text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length; }
}
