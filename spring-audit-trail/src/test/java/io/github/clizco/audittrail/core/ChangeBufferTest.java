package io.github.clizco.audittrail.core;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import io.github.clizco.audittrail.AuditAction;
import io.github.clizco.audittrail.AuditActor;
import io.github.clizco.audittrail.AuditEntry;
import io.github.clizco.audittrail.context.AuditContext;
import org.junit.jupiter.api.Test;

import static io.github.clizco.audittrail.AuditAction.CREATE;
import static io.github.clizco.audittrail.AuditAction.DELETE;
import static io.github.clizco.audittrail.AuditAction.UPDATE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

class ChangeBufferTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-10-05T14:32:10Z"), ZoneOffset.UTC);
    private static final AuditContext ANA = new AuditContext(new AuditActor("7", "ana"), "PUT", "/v/1", "1.1.1.1", "ua");

    private static PendingChange change(AuditAction action, Map<String, Object> oldState, Map<String, Object> newState) {
        return new PendingChange(action, "VEHICLE", "1", oldState, newState, "ABC-123", ANA);
    }

    @Test
    void create_recordsNewState() {
        ChangeBuffer buffer = new ChangeBuffer();
        buffer.add(change(CREATE, null, Map.of("status", "available")));

        List<AuditEntry> entries = buffer.drain(CLOCK);

        assertThat(entries).singleElement().satisfies(e -> {
            assertThat(e.action()).isEqualTo(CREATE);
            assertThat(e.changes()).isEqualTo(Map.of("status", "available"));
            assertThat(e.actor()).isEqualTo(new AuditActor("7", "ana"));
            assertThat(e.path()).isEqualTo("/v/1");
            assertThat(e.entityName()).isEqualTo("ABC-123");
            assertThat(e.timestamp()).isEqualTo(CLOCK.instant());
        });
    }

    @Test
    void delete_recordsLastState() {
        ChangeBuffer buffer = new ChangeBuffer();
        buffer.add(change(DELETE, Map.of("status", "retired"), null));

        assertThat(buffer.drain(CLOCK)).singleElement()
                .satisfies(e -> assertThat(e.changes()).isEqualTo(Map.of("status", "retired")));
    }

    @Test
    void update_onlyChangedFieldsInChanges() {
        ChangeBuffer buffer = new ChangeBuffer();
        buffer.add(change(UPDATE, Map.of("status", "a", "plate", "X"), Map.of("status", "b", "plate", "X")));

        assertThat(buffer.drain(CLOCK)).singleElement().satisfies(
                e -> assertThat(e.changes()).isEqualTo(Map.of("status", Map.of("old", "a", "new", "b"))));
    }

    @Test
    void update_withNoRealDifference_isDropped() {
        ChangeBuffer buffer = new ChangeBuffer();
        buffer.add(change(UPDATE, Map.of("status", "a"), Map.of("status", "a")));

        assertThat(buffer.drain(CLOCK)).isEmpty();
    }

    @Test
    void createThenUpdate_isOneCreateWithFinalState() {
        ChangeBuffer buffer = new ChangeBuffer();
        buffer.add(change(CREATE, null, Map.of("status", "a")));
        buffer.add(change(UPDATE, Map.of("status", "a"), Map.of("status", "b")));

        assertThat(buffer.drain(CLOCK)).singleElement().satisfies(e -> {
            assertThat(e.action()).isEqualTo(CREATE);
            assertThat(e.changes()).isEqualTo(Map.of("status", "b"));
        });
    }

    @Test
    void updateThenDelete_isOneDelete() {
        ChangeBuffer buffer = new ChangeBuffer();
        buffer.add(change(UPDATE, Map.of("status", "a"), Map.of("status", "b")));
        buffer.add(change(DELETE, Map.of("status", "b"), null));

        assertThat(buffer.drain(CLOCK)).singleElement().satisfies(e -> {
            assertThat(e.action()).isEqualTo(DELETE);
            assertThat(e.changes()).isEqualTo(Map.of("status", "b"));
        });
    }

    @Test
    void createThenDelete_isNothing() {
        ChangeBuffer buffer = new ChangeBuffer();
        buffer.add(change(CREATE, null, Map.of("status", "a")));
        buffer.add(change(DELETE, Map.of("status", "a"), null));

        assertThat(buffer.drain(CLOCK)).isEmpty();
    }

    @Test
    void updateThenUpdate_keepsFirstOldAndLastNew() {
        ChangeBuffer buffer = new ChangeBuffer();
        buffer.add(change(UPDATE, Map.of("status", "a"), Map.of("status", "b")));
        buffer.add(change(UPDATE, Map.of("status", "b"), Map.of("status", "c")));

        assertThat(buffer.drain(CLOCK)).singleElement().satisfies(
                e -> assertThat(e.changes()).isEqualTo(Map.of("status", Map.of("old", "a", "new", "c"))));
    }

    @Test
    void differentEntities_keepInsertionOrder() {
        ChangeBuffer buffer = new ChangeBuffer();
        buffer.add(new PendingChange(CREATE, "VEHICLE", "2", null, Map.of("a", 1), null, ANA));
        buffer.add(new PendingChange(CREATE, "WORKSHOP", "1", null, Map.of("a", 1), null, ANA));
        buffer.add(new PendingChange(CREATE, "VEHICLE", "1", null, Map.of("a", 1), null, ANA));

        assertThat(buffer.drain(CLOCK)).extracting(AuditEntry::entityType, AuditEntry::entityId)
                .containsExactly(tuple("VEHICLE", "2"), tuple("WORKSHOP", "1"), tuple("VEHICLE", "1"));
    }

    @Test
    void drain_emptiesTheBuffer() {
        ChangeBuffer buffer = new ChangeBuffer();
        buffer.add(change(CREATE, null, Map.of("status", "a")));
        buffer.drain(CLOCK);

        assertThat(buffer.drain(CLOCK)).isEmpty();
    }
}
