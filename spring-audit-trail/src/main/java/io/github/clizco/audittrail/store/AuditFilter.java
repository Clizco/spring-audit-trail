package io.github.clizco.audittrail.store;

import java.time.Instant;

import io.github.clizco.audittrail.AuditAction;
import io.github.clizco.audittrail.AuditEntry;

/**
 * Query criteria. {@code null} fields match anything; {@code from} is inclusive and {@code to} exclusive.
 */
public record AuditFilter(String entityType, String entityId, String actorId, AuditAction action, Instant from,
        Instant to) {

    public static AuditFilter all() {
        return new AuditFilter(null, null, null, null, null, null);
    }

    /** Whether {@code entry} matches this filter. */
    public boolean matches(AuditEntry entry) {
        return (entityType == null || entityType.equals(entry.entityType()))
                && (entityId == null || entityId.equals(entry.entityId()))
                && (actorId == null || actorId.equals(entry.actor().id()))
                && (action == null || action == entry.action())
                && (from == null || !entry.timestamp().isBefore(from))
                && (to == null || entry.timestamp().isBefore(to));
    }
}
