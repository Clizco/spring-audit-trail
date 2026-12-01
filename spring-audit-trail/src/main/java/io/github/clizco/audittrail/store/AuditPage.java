package io.github.clizco.audittrail.store;

import java.util.List;

import io.github.clizco.audittrail.AuditEntry;

/** One page of query results. */
public record AuditPage(List<AuditEntry> items, int page, int size, long total) {

    public AuditPage {
        items = List.copyOf(items);
    }
}
