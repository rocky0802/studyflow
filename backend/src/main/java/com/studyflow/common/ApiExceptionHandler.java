package com.studyflow.common;

import com.studyflow.auth.AuthController;
import com.studyflow.user.UserProfileController;
import com.studyflow.chat.controller.ChatController;
import com.studyflow.model.controller.ModelController;
import com.studyflow.model.controller.ProviderController;
import com.studyflow.bot.BotController;
import com.studyflow.bot.BotWebhookController;
import com.studyflow.tasks.ScheduledTaskController;
import com.studyflow.notes.NotesController;
import com.studyflow.recording.controller.RecordingController;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.http.converter.HttpMessageNotReadableException;
import java.util.Map;

@RestControllerAdvice(assignableTypes = {AuthController.class, UserProfileController.class, ChatController.class, ModelController.class, ProviderController.class, BotController.class, BotWebhookController.class, ScheduledTaskController.class, NotesController.class, RecordingController.class})
public class ApiExceptionHandler {
  @ExceptionHandler(ApiException.class)
  public ResponseEntity<?> api(ApiException e) { return error(e.status(), e.code(), e.getMessage()); }

  @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
  public ResponseEntity<?> status(org.springframework.web.server.ResponseStatusException e) {
    int status = e.getStatusCode().value();
    String message = status == 409 ? "该邮箱已注册" : status == 401 ? "邮箱或密码错误" : "请求无法处理";
    return error(status, status == 409 ? "EMAIL_ALREADY_REGISTERED" : "REQUEST_REJECTED", message);
  }

  @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class, IllegalArgumentException.class, jakarta.validation.ConstraintViolationException.class})
  public ResponseEntity<?> validation(Exception e) { return error(400, "INVALID_REQUEST", "请求参数格式或范围不正确"); }

  @ExceptionHandler(DataIntegrityViolationException.class)
  public ResponseEntity<?> conflict(Exception e) { return error(409, "CONFLICT", "数据约束冲突，请刷新后重试"); }

  @ExceptionHandler(Exception.class)
  public ResponseEntity<?> unexpected(Exception e) { return error(500, "INTERNAL_ERROR", "服务暂时不可用，请稍后重试"); }

  private ResponseEntity<?> error(int status, String code, String message) {
    return ResponseEntity.status(status).contentType(org.springframework.http.MediaType.APPLICATION_JSON)
        .body(Map.of("success", false, "code", code, "message", message));
  }
}
