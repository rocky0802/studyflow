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
import com.studyflow.location.controller.LocationController;
import com.studyflow.weather.WeatherController;
import com.studyflow.mail.MailController;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.http.converter.HttpMessageNotReadableException;
import java.util.Map;
import jakarta.servlet.http.HttpServletRequest;
import com.studyflow.logging.AccessFilter;
import org.slf4j.MDC;

@RestControllerAdvice(basePackages={"com.studyflow.ocr","com.studyflow.agent","com.studyflow.learning","com.studyflow.knowledge.controller","com.studyflow.notification.controller","com.studyflow.recording.controller","com.studyflow.workspace.controller"},assignableTypes = {AuthController.class, UserProfileController.class, ChatController.class, com.studyflow.attachment.controller.AttachmentController.class, ModelController.class, com.studyflow.model.controller.ImageController.class, ProviderController.class, BotController.class, BotWebhookController.class, ScheduledTaskController.class, NotesController.class, LocationController.class, WeatherController.class, MailController.class})
public class ApiExceptionHandler {
  @ExceptionHandler(ApiException.class)
  public ResponseEntity<?> api(ApiException e,HttpServletRequest request) { AccessFilter.failure(request,e.status(),e);return error(e.status(), e.code(), e.getMessage()); }

  @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
  public ResponseEntity<?> status(org.springframework.web.server.ResponseStatusException e,HttpServletRequest request) {
    int status = e.getStatusCode().value();
    AccessFilter.failure(request,status,e);
    String message = status == 409 ? "该邮箱已注册" : status == 401 ? "邮箱或密码错误" : "请求无法处理";
    return error(status, status == 409 ? "EMAIL_ALREADY_REGISTERED" : "REQUEST_REJECTED", message);
  }

  @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
  public ResponseEntity<?> oversized(Exception e,HttpServletRequest request) { AccessFilter.failure(request,413,e);return error(413,"BODY_TOO_LARGE","上传文件超过大小限制"); }

  @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class, IllegalArgumentException.class, jakarta.validation.ConstraintViolationException.class,
      org.springframework.web.bind.MissingServletRequestParameterException.class,org.springframework.web.multipart.support.MissingServletRequestPartException.class,org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class})
  public ResponseEntity<?> validation(Exception e,HttpServletRequest request) { AccessFilter.failure(request,400,e);return error(400, "INVALID_REQUEST", "请求参数格式或范围不正确"); }

  @ExceptionHandler(org.springframework.dao.DataAccessException.class)
  public ResponseEntity<?> conflict(org.springframework.dao.DataAccessException e,HttpServletRequest request) {
    String trace=MDC.get("traceId");
    boolean conflict=e instanceof DataIntegrityViolationException;
    AccessFilter.failure(request,conflict?409:500,e);
    return error(conflict?409:500,conflict?"CONFLICT":"DATABASE_ERROR",(conflict?"数据关联或字段约束冲突":"数据读写失败")+"，请联系管理员，追踪编号："+trace);
  }

  @ExceptionHandler(Exception.class)
  public ResponseEntity<?> unexpected(Exception e,jakarta.servlet.http.HttpServletRequest request) {
    // A disconnected notification stream already sent its headers; never write a second JSON response.
    if(AccessFilter.notificationStreamInterrupted(request,e))return null;
    String trace=MDC.get("traceId");
    AccessFilter.failure(request,500,e);
    return error(500,"INTERNAL_ERROR","服务暂时不可用，请稍后重试，追踪编号："+trace);
  }

  private ResponseEntity<?> error(int status, String code, String message) {
    return ResponseEntity.status(status).contentType(org.springframework.http.MediaType.APPLICATION_JSON)
        .body(Map.of("success", false, "code", code, "message", message));
  }
}
