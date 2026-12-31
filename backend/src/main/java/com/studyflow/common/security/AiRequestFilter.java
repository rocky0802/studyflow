package com.studyflow.common.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.common.ApiException;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.*;
import java.util.Map;

/** Bounds decoded JSON bodies and authenticates before MVC deserialization. */
@Component
public class AiRequestFilter extends OncePerRequestFilter {
  private static final int LIMIT=256*1024;
  private final CurrentUser users;private final ObjectMapper json;
  public AiRequestFilter(CurrentUser users,ObjectMapper json) { this.users=users;this.json=json; }
  @Override protected boolean shouldNotFilter(HttpServletRequest r) { String path=r.getRequestURI().substring(r.getContextPath().length());return "OPTIONS".equals(r.getMethod()) || !(path.startsWith("/api/ocr/") || path.startsWith("/api/workspace/") || path.startsWith("/api/learning/") || path.startsWith("/api/ai/") || path.startsWith("/api/chat/") || path.startsWith("/api/location/") || path.startsWith("/api/knowledge-") || path.startsWith("/api/knowledge/") || path.startsWith("/api/notification")); }
  @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain) throws ServletException,IOException {
    try {
      users.require(request);
      if ("POST".equals(request.getMethod()) && java.util.Set.of(request.getContextPath()+"/api/chat/attachments",request.getContextPath()+"/api/ocr/files").contains(request.getRequestURI())
          && "application/octet-stream".equalsIgnoreCase(request.getContentType())) {
        // The storage layer enforces a per-format limit while streaming, including chunked requests.
        chain.doFilter(request,response);return;
      }
      if("POST".equals(request.getMethod()) && request.getRequestURI().equals(request.getContextPath()+"/api/ai/images/edits")
          && request.getContentType()!=null && request.getContentType().startsWith("multipart/form-data")) {
        if(request.getContentLengthLong()>6*1024*1024) throw new ApiException(413,"BODY_TOO_LARGE","编辑请求不能超过 6MB");
        chain.doFilter(request,response);return;
      }
      if(request.getContentLengthLong()>LIMIT) throw new ApiException(413,"BODY_TOO_LARGE","请求内容过大");
      if(!java.util.Set.of("POST","PUT","PATCH").contains(request.getMethod())) { chain.doFilter(request,response);return; }
      byte[] bytes=request.getInputStream().readNBytes(LIMIT+1);
      if(bytes.length>LIMIT) throw new ApiException(413,"BODY_TOO_LARGE","请求内容过大");
      var wrapper=new HttpServletRequestWrapper(request) {
        @Override public ServletInputStream getInputStream() {
          var input=new ByteArrayInputStream(bytes);
          return new ServletInputStream() {
            public int read() { return input.read(); }
            public int read(byte[] b,int off,int len) { return input.read(b,off,len); }
            public boolean isFinished() { return input.available()==0; }
            public boolean isReady() { return true; }
            public void setReadListener(ReadListener listener) { throw new UnsupportedOperationException(); }
          };
        }
        @Override public BufferedReader getReader() { return new BufferedReader(new InputStreamReader(getInputStream(),java.nio.charset.StandardCharsets.UTF_8)); }
      };
      chain.doFilter(wrapper,response);
    } catch(ApiException e) {
      com.studyflow.logging.AccessFilter.failure(request,e.status(),e);
      response.setStatus(e.status());response.setContentType("application/json");response.setCharacterEncoding("UTF-8");
      json.writeValue(response.getOutputStream(),Map.of("success",false,"code",e.code(),"message",e.getMessage()));
    }
  }
}
