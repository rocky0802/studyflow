package com.studyflow.ocr;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.studyflow.common.ApiException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

class OcrServiceTest {
  private final OcrClient client = mock(OcrClient.class);
  private final OcrService service = new OcrService(client);
  private final MockMultipartFile file = new MockMultipartFile("file", "test.png", "image/png", new byte[]{1});

  private OcrService.Settings settings(String id) {
    return new OcrService.Settings(id, "GENERAL", OcrClient.ENGINE, "zh-en", List.of(), null);
  }

  @Test
  void onlyOwnerCanConsumeUploadAndReadResults() throws Exception {
    var text = JsonNodeFactory.instance.objectNode().put("originalText", "学习 StudyFlow");
    when(client.recognize(any(byte[].class), isNull(), eq(false))).thenReturn(text);
    var request = settings(service.upload(1, file));
    assertEquals(404, assertThrows(ApiException.class, () -> service.create(2, request)).status());
    var task = service.create(1, request);
    assertEquals("COMPLETED", task.status());
    assertEquals(task.id(), service.result(1, task.id()).path("taskId").asText());
    assertThrows(ApiException.class, () -> service.create(1, request));
    assertThrows(ApiException.class, () -> service.task(2, task.id()));
    assertThrows(ApiException.class, () -> service.result(2, task.id()));
    verify(client, times(1)).recognize(any(byte[].class), isNull(), eq(false));
  }

  @Test
  void failedRequestReleasesEngine() throws Exception {
    when(client.recognize(any(byte[].class), isNull(), eq(false))).thenThrow(new ApiException(503, "OCR_OFFLINE", "offline"))
        .thenReturn(JsonNodeFactory.instance.objectNode().put("originalText", ""));
    var first = settings(service.upload(1, file));
    assertEquals(503, assertThrows(ApiException.class, () -> service.create(1, first)).status());
    var task = service.create(1, settings(service.upload(1, file)));
    assertEquals("", service.result(1, task.id()).path("originalText").asText());
  }

  @Test
  void rejectsEmptyFilesAndUnsupportedModesBeforeInference() throws Exception {
    assertThrows(ApiException.class, () -> service.upload(1, new MockMultipartFile("file", new byte[0])));
    var formula = new OcrService.Settings(service.upload(1, file), "FORMULA", OcrClient.ENGINE, "zh-en", List.of(), null);
    assertEquals(400, assertThrows(ApiException.class, () -> service.create(1, formula)).status());
    verifyNoInteractions(client);
  }

  @Test
  void validatesSplitBeforeConsumingFileAndForwardsIt() throws Exception {
    var base = settings(service.upload(1, file));
    var invalid = new OcrService.Settings(base.fileId(), base.mode(), base.engineId(), base.language(), List.of(), 1.0);
    assertEquals(400, assertThrows(ApiException.class, () -> service.create(1, invalid)).status());
    when(client.recognize(any(byte[].class), eq(0.55), eq(false))).thenReturn(JsonNodeFactory.instance.objectNode());
    var valid = new OcrService.Settings(base.fileId(), base.mode(), base.engineId(), base.language(), List.of(), 0.55);
    service.create(1, valid);
    verify(client).recognize(any(byte[].class), eq(0.55), eq(false));
  }

  @Test
  void handwritingCanUseSplitWithoutChangingDefaultMode() throws Exception {
    var base = settings(service.upload(1, file));
    var notes = new OcrService.Settings(base.fileId(), "HANDWRITING", base.engineId(), base.language(), List.of(), 0.55);
    when(client.recognize(any(byte[].class), eq(0.55), eq(true))).thenReturn(JsonNodeFactory.instance.objectNode());
    assertEquals("HANDWRITING", service.create(1, notes).mode());
    verify(client).recognize(any(byte[].class), eq(0.55), eq(true));
  }
}
