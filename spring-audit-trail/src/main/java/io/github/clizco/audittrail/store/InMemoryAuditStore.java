package io.github.clizco.audittrail.store;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

import io.github.clizco.audittrail.AuditEntry;

/** Keeps the latest {@code limit} entries in memory. Thread-safe. Great for tests and demos. */
public class InMemoryAuditStore implements AuditQueryStore {

    private final int limit;
    private final Deque<AuditEntry> entries = new ArrayDeque<>();

    public InMemoryAuditStore(int limit) {
        if (limit < 1) {
            throw new IllegalArgumentException("limit must be at least 1");
        }
        this.limit = limit;
    }

    @Override
    public synchronized void save(AuditEntry entry) {
        entries.addFirst(entry);
        while (entries.size() > limit) {
            entries.removeLast();
        }
    }

    @Override
    public synchronized AuditPage find(AuditFilter filter, int page, int size) {
        List<AuditEntry> matching = entries.stream().filter(filter::matches).toList();
        List<AuditEntry> items = matching.stream().skip((long) page * size).limit(size).toList();
        return new AuditPage(items, page, size, matching.size());
    }
}
