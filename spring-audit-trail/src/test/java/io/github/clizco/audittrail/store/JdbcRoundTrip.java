package io.github.clizco.audittrail.store;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;

import io.github.clizco.audittrail.AuditAction;
import io.github.clizco.audittrail.AuditActor;
import io.github.clizco.audittrail.AuditEntry;

import static org.assertj.core.api.Assertions.assertThat;

/** Shared round-trip check for H2 and PostgreSQL. */
final class JdbcRoundTrip {

    private JdbcRoundTrip() {
    }

    static void assertRoundTrip(JdbcAuditStore store) {
        Map<String, Object> diff = new LinkedHashMap<>();
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("old", "available");
        status.put("new", "in_workshop");
        diff.put("status", status);
        Instant at = Instant.parse("2026-10-05T14:32:10.123Z");
        AuditEntry original = new AuditEntry(null, AuditAction.UPDATE, "VEHICLE", "42", "ABC-123", diff,
                new AuditActor("7", "ana"), "PUT", "/vehicles/42", "203.0.113.10", "Mozilla/5.0", at);

        store.save(original);
        AuditEntry loaded = store.find(AuditFilter.all(), 0, 10).items().getFirst();

        assertThat(loaded.id()).isEqualTo(original.id());
        assertThat(loaded.action()).isEqualTo(AuditAction.UPDATE);
        assertThat(loaded.entityType()).isEqualTo("VEHICLE");
        assertThat(loaded.entityId()).isEqualTo("42");
        assertThat(loaded.entityName()).isEqualTo("ABC-123");
        assertThat(loaded.changes()).isEqualTo(Map.of("status", Map.of("old", "available", "new", "in_workshop")));
        assertThat(loaded.actor()).isEqualTo(new AuditActor("7", "ana"));
        assertThat(loaded.method()).isEqualTo("PUT");
        assertThat(loaded.path()).isEqualTo("/vehicles/42");
        assertThat(loaded.ip()).isEqualTo("203.0.113.10");
        assertThat(loaded.userAgent()).isEqualTo("Mozilla/5.0");
        assertThat(loaded.timestamp()).isEqualTo(at.truncatedTo(ChronoUnit.MILLIS));
    }
}
