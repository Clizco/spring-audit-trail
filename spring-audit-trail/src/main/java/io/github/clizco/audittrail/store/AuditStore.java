package io.github.clizco.audittrail.store;

import java.util.List;

import io.github.clizco.audittrail.AuditEntry;

/** Where audit entries are written. Implementations only need {@link #save}. */
@FunctionalInterface
public interface AuditStore {

    void save(AuditEntry entry);

    default void saveAll(List<AuditEntry> entries) {
        entries.forEach(this::save);
    }
}
