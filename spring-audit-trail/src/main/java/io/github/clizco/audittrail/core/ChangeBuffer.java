package io.github.clizco.audittrail.core;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import io.github.clizco.audittrail.AuditAction;
import io.github.clizco.audittrail.AuditEntry;
import io.github.clizco.audittrail.context.AuditContext;

/**
 * Collects the changes of one transaction and merges them into one entry per entity.
 * Not thread-safe: one buffer belongs to one transaction.
 */
public final class ChangeBuffer {

    private final Map<String, Merged> changes = new LinkedHashMap<>();

    public void add(PendingChange change) {
        String key = change.entityType() + ":" + change.entityId();
        Merged existing = changes.get(key);
        if (existing == null) {
            changes.put(key, new Merged(change));
            return;
        }
        if (existing.action == AuditAction.CREATE && change.action() == AuditAction.DELETE) {
            changes.remove(key);
            return;
        }
        existing.merge(change);
    }

    public boolean isEmpty() {
        return changes.isEmpty();
    }

    /** Builds the entries, in first-seen order, and empties the buffer. */
    public List<AuditEntry> drain(Clock clock) {
        Instant now = clock.instant();
        List<AuditEntry> entries = new ArrayList<>();
        for (Merged merged : changes.values()) {
            Map<String, Object> recorded = merged.changes();
            if (merged.action == AuditAction.UPDATE && recorded.isEmpty()) {
                continue;
            }
            AuditContext ctx = merged.context;
            entries.add(new AuditEntry(null, merged.action, merged.entityType, merged.entityId, merged.entityName,
                    recorded, ctx.actor(), ctx.method(), ctx.path(), ctx.ip(), ctx.userAgent(), now));
        }
        changes.clear();
        return entries;
    }

    private static final class Merged {

        private AuditAction action;
        private final String entityType;
        private final String entityId;
        private final Map<String, Object> oldState;
        private Map<String, Object> newState;
        private String entityName;
        private AuditContext context;

        Merged(PendingChange change) {
            this.action = change.action();
            this.entityType = change.entityType();
            this.entityId = change.entityId();
            this.oldState = change.oldState();
            this.newState = change.newState();
            this.entityName = change.entityName();
            this.context = change.context();
        }

        void merge(PendingChange change) {
            this.newState = change.newState();
            if (change.entityName() != null) {
                this.entityName = change.entityName();
            }
            this.context = change.context();
            if (change.action() == AuditAction.DELETE) {
                // The DELETE entry records the last state before deletion.
                this.action = AuditAction.DELETE;
                this.newState = change.oldState();
            }
            else if (this.action == AuditAction.DELETE) {
                // Deleted and re-created with the same id: an update from the deleted state.
                this.action = AuditAction.UPDATE;
            }
        }

        Map<String, Object> changes() {
            return switch (action) {
                case CREATE, DELETE -> (newState == null) ? oldState : newState;
                case UPDATE -> diff(oldState, newState);
            };
        }

        private static Map<String, Object> diff(Map<String, Object> before, Map<String, Object> after) {
            Map<String, Object> old = (before == null) ? Map.of() : before;
            Map<String, Object> current = (after == null) ? Map.of() : after;
            Set<String> keys = new LinkedHashSet<>(old.keySet());
            keys.addAll(current.keySet());
            Map<String, Object> diff = new LinkedHashMap<>();
            for (String key : keys) {
                Object o = old.get(key);
                Object n = current.get(key);
                if (!Objects.equals(o, n)) {
                    Map<String, Object> pair = new LinkedHashMap<>();
                    pair.put("old", o);
                    pair.put("new", n);
                    diff.put(key, pair);
                }
            }
            return diff;
        }
    }
}
