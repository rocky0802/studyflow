import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.time.Duration;
import java.time.Instant;
import java.util.Properties;

/** Run from backend/ with Connector/J on the classpath. Prints aggregates, never credentials. */
class IncidentInventory {
  public static void main(String[] args) {
    var config = new Properties();
    try (Reader reader = Files.newBufferedReader(Path.of(".env"))) {
      config.load(reader);
      DriverManager.setLoginTimeout(8);
      try (Connection db = DriverManager.getConnection(
          config.getProperty("DB_URL"), config.getProperty("DB_USERNAME"), config.getProperty("DB_PASSWORD"))) {
        db.setReadOnly(true);
        db.setAutoCommit(false);
        try (Statement sql = db.createStatement()) {
          sql.setQueryTimeout(10);
          sql.execute("START TRANSACTION READ ONLY");
          try (ResultSet r = sql.executeQuery("""
              SELECT @@global.time_zone,@@session.time_zone,@@system_time_zone,
                CURRENT_TIMESTAMP(3),UNIX_TIMESTAMP(CURRENT_TIMESTAMP(3))
              """)) {
            r.next();
            long epochMs = r.getBigDecimal(5).movePointRight(3).longValueExact();
            System.out.printf("Clock: global=%s session=%s system=%s epoch=%s jdbc=%s skewMs=%d%n",
                r.getString(1),r.getString(2),r.getString(3),Instant.ofEpochMilli(epochMs),r.getTimestamp(4).toInstant(),
                Duration.between(Instant.ofEpochMilli(epochMs),Instant.now()).toMillis());
          }
          print(sql, "Flyway", "SELECT version,success FROM flyway_schema_history ORDER BY installed_rank DESC LIMIT 4");
          print(sql, "Sessions", """
              SELECT COUNT(*) AS total,
                COUNT(CASE WHEN revoked_at IS NULL AND expires_at>CURRENT_TIMESTAMP THEN 1 END) AS active,
                COUNT(CASE WHEN revoked_at IS NOT NULL THEN 1 END) AS revoked,
                COUNT(CASE WHEN expires_at<=CURRENT_TIMESTAMP THEN 1 END) AS expired,
                COUNT(CASE WHEN user_agent IS NULL AND revoked_at IS NULL AND expires_at>CURRENT_TIMESTAMP THEN 1 END) AS active_unknown
              FROM studyflow_user_sessions WHERE user_id=1
              """);
          print(sql, "Device IDs", """
              SELECT COUNT(DISTINCT device_id) AS known_active_devices,
                COUNT(CASE WHEN device_id IS NULL THEN 1 END) AS unassociated_active
              FROM studyflow_user_sessions WHERE user_id=1 AND revoked_at IS NULL AND expires_at>CURRENT_TIMESTAMP
              """);
          print(sql, "Legacy", """
              SELECT COUNT(*) AS tokens,COUNT(CASE WHEN t.expires_at>CURRENT_TIMESTAMP THEN 1 END) AS active
              FROM studyflow_tokens t JOIN studyflow_users u ON u.email=t.email WHERE u.id=1
              """);
          print(sql, "Inbox", """
              SELECT COUNT(*) AS visible,COUNT(CASE WHEN read_at IS NULL THEN 1 END) AS unread
              FROM studyflow_notifications WHERE user_id=1 AND visible=TRUE AND deleted_at IS NULL
              """);
          print(sql, "Task plans", """
              SELECT id,schedule_type,schedule_status,timezone,JSON_EXTRACT(schedule_config,'$.runTime') AS run_time,
                UNIX_TIMESTAMP(next_run_at) AS next_epoch
              FROM studyflow_scheduled_tasks WHERE user_id=1 AND deleted_at IS NULL
              """);
          print(sql, "Incident slots", """
              SELECT l.task_id,UNIX_TIMESTAMP(l.scheduled_at) AS scheduled_epoch,
                MIN(UNIX_TIMESTAMP(l.started_at)) AS started_first_epoch,MAX(UNIX_TIMESTAMP(l.started_at)) AS started_last_epoch,
                COUNT(DISTINCT l.execution_id) AS executions,COUNT(DISTINCT n.id) AS linked_notifications,
                COUNT(DISTINCT CASE WHEN n.visible=TRUE AND n.deleted_at IS NULL AND n.read_at IS NULL THEN n.id END) AS unread,
                COUNT(DISTINCT CASE WHEN n.visible=TRUE AND n.deleted_at IS NULL AND n.read_at IS NULL
                  AND NOT EXISTS(SELECT 1 FROM studyflow_notification_delivery d WHERE d.message_id=n.id) THEN n.id END) AS unread_in_app_only
              FROM studyflow_task_execution_logs l
              LEFT JOIN studyflow_notifications n ON n.id=l.notification_id AND n.user_id=l.user_id
                AND n.related_id=l.task_id AND n.event_type='REMINDER' AND n.event_key=CONCAT('REMINDER:',l.execution_id)
              WHERE l.user_id=1 AND l.trigger_type='scheduled' AND l.retry_count=0 AND l.execution_status='SUCCESS'
                AND l.task_id IN ('22c832bb-671d-42b0-bdfb-c1fc5a47d78b','b422e180-7879-4d7f-840f-c5f3e5c58c9c')
                AND l.started_at>=FROM_UNIXTIME(1798329600) AND l.started_at<FROM_UNIXTIME(1798502400)
              GROUP BY l.task_id,l.scheduled_at ORDER BY l.task_id,l.scheduled_at
              """);
        } finally { db.rollback(); }
      }
    } catch (Exception e) {
      for (Throwable cause=e;cause!=null;cause=cause.getCause()) {
        System.err.println(cause.getClass().getSimpleName()+(cause instanceof SQLException s ? " SQLState="+s.getSQLState() : ""));
      }
      System.exit(1);
    }
  }

  private static void print(Statement sql, String label, String query) {
    try (ResultSet rows = sql.executeQuery(query)) {
      var meta = rows.getMetaData();
      while (rows.next()) {
        var line = new StringBuilder(label).append(':');
        for (int i=1;i<=meta.getColumnCount();i++) line.append(' ').append(meta.getColumnLabel(i)).append('=').append(rows.getString(i));
        System.out.println(line);
      }
    } catch (SQLException e) { System.out.println(label+": unavailable, SQLState="+e.getSQLState()); }
  }
}
