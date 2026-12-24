import java.nio.file.*;
import java.sql.*;
import java.io.*;
import java.util.*;

/** Read-only inventory. Does not start Spring, run DDL or print credentials/content. */
class DatabaseInventory {
  public static void main(String[] args) throws Exception {
    Properties env = new Properties();
    try (Reader reader = Files.newBufferedReader(Path.of(".env"))) { env.load(reader); }
    try (Connection c = DriverManager.getConnection(env.getProperty("DB_URL"), env.getProperty("DB_USERNAME"), env.getProperty("DB_PASSWORD"))) {
      c.setReadOnly(true); c.setAutoCommit(false);
      DatabaseMetaData meta = c.getMetaData();
      System.out.println("Database: " + meta.getDatabaseProductName() + " " + meta.getDatabaseProductVersion());
      try (ResultSet tables = meta.getTables(c.getCatalog(), null, "%", new String[]{"TABLE"})) {
        while (tables.next()) {
          String table = tables.getString("TABLE_NAME");
          System.out.println("TABLE " + table);
          try (ResultSet cols = meta.getColumns(c.getCatalog(), null, table, "%")) { while (cols.next()) System.out.println("  " + cols.getString("COLUMN_NAME") + " " + cols.getString("TYPE_NAME") + "(" + cols.getInt("COLUMN_SIZE") + ") nullable=" + cols.getInt("NULLABLE") + " auto=" + cols.getString("IS_AUTOINCREMENT")); }
          try (ResultSet fk = meta.getImportedKeys(c.getCatalog(), null, table)) { while (fk.next()) System.out.println("  FK " + fk.getString("FK_NAME") + " " + fk.getString("FKCOLUMN_NAME") + " -> " + fk.getString("PKTABLE_NAME") + "." + fk.getString("PKCOLUMN_NAME")); }
          try (ResultSet idx = meta.getIndexInfo(c.getCatalog(), null, table, false, false)) { while (idx.next()) if (idx.getString("INDEX_NAME") != null) System.out.println("  INDEX " + idx.getString("INDEX_NAME") + " " + idx.getString("COLUMN_NAME") + " unique=" + !idx.getBoolean("NON_UNIQUE")); }
        }
      }
      try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery("SELECT COUNT(*) AS total, SUM(CASE WHEN id < 100000000 OR id > 999999999 THEN 1 ELSE 0 END) AS legacy_ids FROM studyflow_users")) { if(rs.next()) System.out.println("USERS total=" + rs.getLong(1) + " legacy_ids=" + rs.getLong(2)); }
      c.rollback();
    }
  }
}
