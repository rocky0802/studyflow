package com.studyflow;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

class MigrationResourcesTest {
  @Test void originalLearningMigrationIsStillResolvableBeforeItsUpgrade() {
    // Resolve packaged resources only. The scripts themselves require MySQL.
    var migrations = Flyway.configure().dataSource("jdbc:h2:mem:migration_resources", "sa", "")
        .locations("classpath:db/migration").load().info().pending();
    var versions = Arrays.stream(migrations).filter(m -> m.getVersion() != null).toList();
    assertThat(versions).extracting(m -> m.getVersion().toString()).containsSequence("26", "27", "28", "29");
    assertThat(versions).filteredOn(m -> m.getVersion().toString().equals("26"))
        .extracting(MigrationInfo::getChecksum).containsExactly(-87022701);
  }
}
