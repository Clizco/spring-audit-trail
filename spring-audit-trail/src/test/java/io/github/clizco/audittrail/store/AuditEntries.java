package io.github.clizco.audittrail.store;

import java.time.Instant;
import java.util.Map;

import io.github.clizco.audittrail.AuditAction;
import io.github.clizco.audittrail.AuditActor;
import io.github.clizco.audittrail.AuditEntry;

/** Test helper. */
final class AuditEntries {

    private AuditEntries() {
    }

    static AuditEntry entry(String id, AuditAction action, String type, String entityId, String actorId, Instant at) {
        return new AuditEntry(id, action, type, entityId, null, Map.of("status", "x"),
                new AuditActor(actorId, actorId), "PUT", "/x", "203.0.113.10", "test", at);
    }
}
