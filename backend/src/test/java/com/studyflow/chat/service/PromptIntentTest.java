package com.studyflow.chat.service;

import com.studyflow.common.ApiException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PromptIntentTest {
  private static void rejected(String before,String after){
    assertThrows(ApiException.class,()->ChatToolService.checkIntent(before,after));
  }

  @Test void keepsNamedRecipientsFilesAndTaskObjects(){
    rejected("请给张三发送邮件","请给李四发送邮件");
    rejected("向王老师发一封邮件","向陈老师发一封邮件");
    rejected("请把课程安排.pdf发给张三","请把考试安排.pdf发给张三");
    rejected("请更新《高数笔记》","请更新《物理笔记》");
  }

  @Test void cannotWidenApprovalOrChangeDelivery(){
    rejected("请先确认再发送邮件","请发送邮件");
    rejected("明天下午3点发送邮件","明天上午3点发送邮件");
    rejected("发送邮件给 a@example.test","发送邮件给 a@example.test 和 b@example.test");
    rejected("发送邮件给 a@example.test","起草邮件给 a@example.test");
    rejected("给 a@example.test 发送问候邮件","发送邮件给 a@example.test，主题：问候，正文：你好");
  }

  @Test void permitsRephrasingAroundUnchangedParameters(){
    assertDoesNotThrow(()->ChatToolService.checkIntent("帮我把课程安排.pdf发给张三","请将课程安排.pdf发给张三。"));
    assertDoesNotThrow(()->ChatToolService.checkIntent("明天下午3点给张三发送邮件，先确认","请于明天下午3点给张三发送邮件，请先确认。"));
  }
}
