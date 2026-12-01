package io.github.clizco.audittrail.store;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.zaxxer.hikari.HikariDataSource;
import io.github.clizco.audittrail.AuditActor;
import io.github.clizco.audittrail.AuditEntry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import tools.jackson.databind.json.JsonMapper;

import static io.github.clizco.audittrail.AuditAction.CREATE;
import static io.github.clizco.audittrail.AuditAction.DELETE;
import static io.github.clizco.audittrail.AuditAction.UPDATE;
import static io.github.clizco.audittrail.store.AuditEntries.entry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JdbcAuditStoreH2Test {

    private static final Instant T0 = Instant.parse("2026-10-05T14:00:00Z");

    private JdbcTemplate jdbc;
    private JdbcAuditStore store;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                "jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1", "sa", ""));
        store = new JdbcAuditStore(jdbc, JsonMapper.builder().build(), "audit_logs", true);
    }

    @Test
    void saveAndFind_roundTripsAllFields() {
        JdbcRoundTrip.assertRoundTrip(store);
    }

    @Test
    void overlongValues_areTruncatedNotLost() {
        AuditEntry original = new AuditEntry(null, UPDATE, "VEHICLE", "9".repeat(200), "n".repeat(300), Map.of(),
                new AuditActor("a".repeat(200), "b".repeat(300)), "PUT", "/" + "p".repeat(3000), "203.0.113.10",
                "u".repeat(1000), T0);

        store.save(original);

        AuditEntry loaded = store.find(AuditFilter.all(), 0, 1).items().getFirst();
        assertThat(loaded.id()).isEqualTo(original.id());
        assertThat(loaded.userAgent()).hasSize(512);
        assertThat(loaded.entityName()).hasSize(255);
        assertThat(loaded.path()).hasSize(2048);
        assertThat(loaded.entityId()).hasSize(128);
        assertThat(loaded.actor().id()).hasSize(128);
    }

    @Test
    void autoCommitOff_entriesAreStillCommitted() {
        String url = "jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
        HikariDataSource pool = new HikariDataSource();
        pool.setJdbcUrl(url);
        pool.setUsername("sa");
        pool.setAutoCommit(false);
        try (pool) {
            JdbcAuditStore pooled = new JdbcAuditStore(new JdbcTemplate(pool), JsonMapper.builder().build(),
                    "audit_logs", true);
            pooled.save(entry("1", CREATE, "VEHICLE", "1", "ana", T0));

            JdbcTemplate other = new JdbcTemplate(new DriverManagerDataSource(url, "sa", ""));
            assertThat(other.queryForObject("SELECT COUNT(*) FROM audit_logs", Integer.class)).isEqualTo(1);
        }
    }

    @Test
    void sameTimestamp_pagingIsStableAndComplete() {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            ids.add("e" + i);
            store.save(entry("e" + i, CREATE, "VEHICLE", String.valueOf(i), "ana", T0));
        }

        List<String> seen = new ArrayList<>();
        for (int page = 0; page < 4; page++) {
            store.find(AuditFilter.all(), page, 7).items().forEach(e -> seen.add(e.id()));
        }

        assertThat(seen).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(ids);
    }

    @Test
    void createsTableOnFirstWrite() {
        store.save(entry("1", CREATE, "VEHICLE", "1", "ana", T0));

        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM audit_logs", Integer.class);
        assertThat(count).isEqualTo(1);
    }

    @Test
    void find_filtersAndPaginates() {
        store.save(entry("1", CREATE, "VEHICLE", "7", "ana", T0));
        store.save(entry("2", DELETE, "VEHICLE", "7", "ana", T0.plusSeconds(1)));
        store.save(entry("3", DELETE, "WORKSHOP", "7", "bob", T0.plusSeconds(2)));
        store.save(entry("4", UPDATE, "VEHICLE", "8", "ana", T0.plusSeconds(3)));

        assertThat(store.find(new AuditFilter("VEHICLE", null, null, DELETE, null, null), 0, 10).items())
                .extracting("id").containsExactly("2");
        assertThat(store.find(new AuditFilter(null, "7", "ana", null, null, null), 0, 10).items())
                .extracting("id").containsExactly("2", "1");
        assertThat(store.find(new AuditFilter(null, null, null, null, T0.plusSeconds(1), T0.plusSeconds(3)), 0, 10)
                .items()).extracting("id").containsExactly("3", "2");

        AuditPage second = store.find(AuditFilter.all(), 1, 2);
        assertThat(second.items()).extracting("id").containsExactly("2", "1");
        assertThat(second.total()).isEqualTo(4);
    }

    @Test
    void saveAll_writesEveryEntry() {
        store.saveAll(java.util.List.of(entry("1", CREATE, "VEHICLE", "1", "ana", T0),
                entry("2", CREATE, "VEHICLE", "2", "ana", T0)));

        assertThat(store.find(AuditFilter.all(), 0, 10).total()).isEqualTo(2);
    }

    @Test
    void rejectsUnsafeTableName() {
        assertThatThrownBy(() -> new JdbcAuditStore(jdbc, JsonMapper.builder().build(), "audit; drop", true))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
