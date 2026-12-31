package com.studyflow.mail;

import com.studyflow.common.ApiResponse;
import com.studyflow.common.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/mail")
public class MailController {
  private final CurrentUser current; private final MailService service;
  public MailController(CurrentUser current, MailService service) { this.current=current; this.service=service; }

  @GetMapping("/accounts") public ApiResponse<?> accounts(HttpServletRequest r) { return ApiResponse.ok(service.accounts(current.require(r))); }
  @PostMapping("/accounts") public ApiResponse<?> create(HttpServletRequest r, @Valid @RequestBody MailDtos.AccountInput p) { return ApiResponse.ok(service.saveAccount(current.require(r),null,p)); }
  @PutMapping("/accounts/{id}") public ApiResponse<?> update(HttpServletRequest r,@PathVariable String id,@Valid @RequestBody MailDtos.AccountInput p) { return ApiResponse.ok(service.saveAccount(current.require(r),id,p)); }
  @DeleteMapping("/accounts/{id}") public ApiResponse<Void> delete(HttpServletRequest r,@PathVariable String id) { service.deleteAccount(current.require(r),id); return ApiResponse.ok(null); }
  @PutMapping("/accounts/{id}/default") public ApiResponse<Void> setDefault(HttpServletRequest r,@PathVariable String id) { service.setDefault(current.require(r),id); return ApiResponse.ok(null); }
  @PostMapping("/accounts/test") public ApiResponse<?> test(HttpServletRequest r,@Valid @RequestBody MailDtos.AccountInput p) { return ApiResponse.ok(service.test(current.require(r),p.id(),p)); }
  @PostMapping("/accounts/{id}/sync") public ApiResponse<?> sync(HttpServletRequest r,@PathVariable String id) { return ApiResponse.ok(service.sync(current.require(r),id)); }
  @GetMapping("/messages") public ApiResponse<?> messages(HttpServletRequest r,@RequestParam String accountId,@RequestParam(defaultValue="inbox") String folder,@RequestParam(defaultValue="") String keyword,@RequestParam(defaultValue="1") @Min(1) int page,@RequestParam(defaultValue="20") @Min(1) @Max(50) int pageSize,@RequestParam(defaultValue="false") boolean flagged) {
    String requested = flagged ? "flagged" : folder;
    if (!java.util.Set.of("inbox", "flagged").contains(requested.toLowerCase(java.util.Locale.ROOT))) throw com.studyflow.common.ApiException.invalid("邮件文件夹无效");
    return ApiResponse.ok(service.messages(current.require(r),requested,accountId,keyword,false,page,pageSize));
  }
  @GetMapping("/sent") public ApiResponse<?> sent(HttpServletRequest r,@RequestParam String accountId,@RequestParam(defaultValue="") String keyword,@RequestParam(defaultValue="1") @Min(1) int page,@RequestParam(defaultValue="20") @Min(1) @Max(50) int pageSize) { return ApiResponse.ok(service.messages(current.require(r),"sent",accountId,keyword,false,page,pageSize)); }
  @GetMapping("/messages/{id}") public ApiResponse<?> message(HttpServletRequest r,@PathVariable String id) { return ApiResponse.ok(service.message(current.require(r),id)); }
  @PatchMapping("/messages/{id}/read") public ApiResponse<Void> read(HttpServletRequest r,@PathVariable String id) { service.read(current.require(r),id); return ApiResponse.ok(null); }
  @PatchMapping("/messages/{id}/flag") public ApiResponse<Void> flag(HttpServletRequest r,@PathVariable String id,@RequestBody MailDtos.FlagInput p) { service.flag(current.require(r),id,p.flagged()); return ApiResponse.ok(null); }
  @PostMapping("/send") public ApiResponse<?> send(HttpServletRequest r,@Valid @RequestBody MailDtos.SendInput p) { return ApiResponse.ok(service.send(current.require(r),p)); }
  @PostMapping(value="/attachments", consumes=MediaType.MULTIPART_FORM_DATA_VALUE) public ApiResponse<?> upload(HttpServletRequest r,@RequestPart("file") MultipartFile file) { return ApiResponse.ok(service.upload(current.require(r),file)); }
  @GetMapping("/attachments/{id}/download") public ResponseEntity<FileSystemResource> download(HttpServletRequest r,@PathVariable String id) { var file=service.download(current.require(r),id); return ResponseEntity.ok().contentType(safeType(file.contentType())).header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename*=UTF-8''"+URLEncoder.encode(file.name(),StandardCharsets.UTF_8)).body(new FileSystemResource(file.path())); }
  private MediaType safeType(String value) { try{return value==null?MediaType.APPLICATION_OCTET_STREAM:MediaType.parseMediaType(value);}catch(Exception e){return MediaType.APPLICATION_OCTET_STREAM;} }
}
