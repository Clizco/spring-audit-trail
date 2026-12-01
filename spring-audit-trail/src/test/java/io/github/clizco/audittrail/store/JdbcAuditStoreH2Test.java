package io.github.clizco.audittrail.store;

import java.time.Instant;
import java.util.UUID;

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
