package io.github.clizco.audittrail;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * One audit log entry: what changed, who changed it, when and from where.
 *
 * @param id         unique id of the entry (UUID)
 * @param action     CREATE, UPDATE or DELETE
 * @param entityType entity type, e.g. {@code VEHICLE}
 * @param entityId   id of the changed entity
 * @param entityName readable name of the entity, may be {@code null}
 * @param changes    new state (CREATE), last state (DELETE) or {@code {field: {old, new}}} (UPDATE)
 * @param actor      who made the change
 * @param method     HTTP method, {@code null} outside a request
 * @param path       request path, {@code null} outside a request
 * @param ip         client IP, {@code null} outside a request
 * @param userAgent  client user agent, {@code null} outside a request
 * @param timestamp  when the change was committed
 */
public record AuditEntry(String id, AuditAction action, String entityType, String entityId, String entityName,
        Map<String, Object> changes, AuditActor actor, String method, String path, String ip, String userAgent,
        Instant timestamp) {

    public AuditEntry {
        if (id == null) {
            id = UUID.randomUUID().toString();
        }
        changes = (changes == null) ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(changes));
        if (actor == null) {
            actor = AuditActor.system();
        }
    }
}
