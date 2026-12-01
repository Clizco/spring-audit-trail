package io.github.clizco.audittrail.store;

/** A store that can also be queried. Both built-in stores implement it. */
public interface AuditQueryStore extends AuditStore {

    /**
     * Finds entries matching {@code filter}, newest first.
     *
     * @param page zero-based page number
     * @param size page size
     */
    AuditPage find(AuditFilter filter, int page, int size);
}
