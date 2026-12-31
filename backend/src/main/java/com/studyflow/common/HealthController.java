package com.studyflow.common;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HealthController {
  private final DataSource database;
  public HealthController(DataSource database) { this.database=database; }

  @GetMapping("/api/health")
  public ResponseEntity<Map<String,String>> readiness() {
    try(var connection=database.getConnection()) {
      if(connection.isValid(2)) return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("status","UP"));
    } catch(SQLException ignored) { /* Do not disclose connection details. */ }
    return ResponseEntity.status(503).cacheControl(CacheControl.noStore()).body(Map.of("status","DOWN"));
  }
}
