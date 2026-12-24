package com.studyflow.recording.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.studyflow.common.ApiException;
import com.studyflow.model.client.AiModelClient;
import com.studyflow.model.client.CallControl;
import com.studyflow.model.entity.AiModel;
import com.studyflow.model.entity.AiProvider;
import com.studyflow.model.service.ModelService;
import com.studyflow.recording.entity.Recording;
import com.studyflow.recording.mapper.RecordingMapper;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** 转写与摘要的实际执行者，运行在 aiExecutor 线程池里，不持有数据库事务。 */
@Component
public class RecordingWorker {
  private static final Logger log = LoggerFactory.getLogger(RecordingWorker.class);
  private static final int TRANSCRIPT_LIMIT = 12000;
  private static final String SUMMARY_PROMPT = """
      你是学习助理。请基于下面的课堂录音转写文本输出 Markdown，必须包含且只包含这四个二级标题：
      ## 摘要
      ## 知识点
      ## 课堂笔记
      ## 复习提纲
      要求：摘要 150 字以内；知识点用无序列表并标注重要度（必考 / 重点 / 了解）；课堂笔记按讲课顺序提炼要点；
      复习提纲给出 5-8 个自测问题。只输出 Markdown 正文，不要额外解释。
      """;
  private final RecordingMapper recordings;
  private final RecordingStorage storage;
  private final AsrClient asr;
  private final ModelService models;

  public RecordingWorker(RecordingMapper recordings, RecordingStorage storage, AsrClient asr, ModelService models) {
    this.recordings = recordings; this.storage = storage; this.asr = asr; this.models = models;
  }

  public void transcribe(long user, String id) {
    Recording recording = recordings.selectById(id);
    if (recording == null || !recording.getUserId().equals(user)) return;
    if (recording.getAudioKey() == null) { fail(user, id, "TRANSCRIPT", "录音文件缺失，无法转写"); return; }
    if (!asr.available()) { unavailable(user, id, "TRANSCRIPT", "转写服务尚未配置"); return; }
    patch(user, id, Wrappers.<Recording>lambdaUpdate()
        .set(Recording::getTranscriptionStatus, "processing")
        .set(Recording::getLastError, null));
    try {
      byte[] audio = storage.read(user, recording.getAudioKey());
      String text = asr.transcribe(audio, recording.getAudioKey(), recording.getMimeType(),
          AsrClient.languageCode(recording.getLanguage()));
      if (text == null || text.isBlank()) throw new ApiException(502, "ASR_EMPTY", "转写服务未返回文本");
      patch(user, id, Wrappers.<Recording>lambdaUpdate()
          .set(Recording::getTranscriptionStatus, "completed")
          .set(Recording::getTranscriptText, text)
          .set(Recording::getTranscriptLanguage, AsrClient.languageCode(recording.getLanguage()))
          .set(Recording::getLastError, null));
      // 转写完成后自动生成摘要，省掉一次点击；摘要失败不影响转写结果。
      try { summarize(user, id); }
      catch (RuntimeException e) { log.warn("Auto summary failed for a recording: {}", e.getClass().getSimpleName()); }
    } catch (ApiException e) {
      if ("ASR_UNAVAILABLE".equals(e.code())) unavailable(user, id, "TRANSCRIPT", e.getMessage());
      else fail(user, id, "TRANSCRIPT", e.getMessage());
    } catch (RuntimeException e) {
      log.warn("Transcription failed: {}", e.getClass().getSimpleName());
      fail(user, id, "TRANSCRIPT", "转写过程异常，请稍后重试");
    }
  }

  public void summarize(long user, String id) {
    Recording recording = recordings.selectById(id);
    if (recording == null || !recording.getUserId().equals(user)) return;
    String transcript = recording.getTranscriptText();
    if (transcript == null || transcript.isBlank()) { fail(user, id, "SUMMARY", "尚无转写文本，无法生成摘要"); return; }
    AiModel model;
    try { model = models.available(user, null); }
    catch (ApiException e) { unavailable(user, id, "SUMMARY", "未配置可用的默认聊天模型"); return; }
    AiProvider provider = models.provider(user, model.providerId());
    patch(user, id, Wrappers.<Recording>lambdaUpdate()
        .set(Recording::getSummaryStatus, "waiting")
        .set(Recording::getLastError, null));
    try {
      String content = transcript.length() > TRANSCRIPT_LIMIT ? transcript.substring(0, TRANSCRIPT_LIMIT) : transcript;
      var input = new AiModelClient.ChatInput(model.modelId(),
          List.of(new AiModelClient.Turn("system", SUMMARY_PROMPT), new AiModelClient.Turn("user", content)),
          model.temperature() == null ? 0.3 : Math.min(0.3, model.temperature()),
          model.topP(), model.maxOutputTokens() == null ? 1600 : Math.min(model.maxOutputTokens(), 1600));
      var output = models.client(provider).chat(provider, input, new CallControl());
      String summary = output.content();
      if (summary == null || summary.isBlank()) throw new ApiException(502, "EMPTY_MODEL_RESPONSE", "模型未返回摘要内容");
      patch(user, id, Wrappers.<Recording>lambdaUpdate()
          .set(Recording::getSummaryStatus, "completed")
          .set(Recording::getSummaryText, summary)
          .set(Recording::getLastError, null));
    } catch (ApiException e) {
      fail(user, id, "SUMMARY", e.getMessage());
    } catch (RuntimeException e) {
      log.warn("Summary failed: {}", e.getClass().getSimpleName());
      fail(user, id, "SUMMARY", "摘要生成失败，请稍后重试");
    }
  }

  private void patch(long user, String id, com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Recording> update) {
    recordings.update(null, update.eq(Recording::getId, id).eq(Recording::getUserId, user));
  }

  private void fail(long user, String id, String stage, String message) {
    setStatus(user, id, stage, "failed", message);
  }

  private void unavailable(long user, String id, String stage, String message) {
    setStatus(user, id, stage, "unavailable", message);
  }

  private void setStatus(long user, String id, String stage, String status, String message) {
    var update = Wrappers.<Recording>lambdaUpdate().set(Recording::getLastError, truncate(message));
    if ("TRANSCRIPT".equals(stage)) update.set(Recording::getTranscriptionStatus, status);
    else update.set(Recording::getSummaryStatus, status);
    patch(user, id, update);
  }

  private String truncate(String message) {
    if (message == null) return null;
    return message.length() > 280 ? message.substring(0, 280) : message;
  }
}
