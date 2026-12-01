package io.github.clizco.audittrail.store;

import java.time.Instant;

import org.junit.jupiter.api.Test;

import static io.github.clizco.audittrail.AuditAction.CREATE;
import static io.github.clizco.audittrail.AuditAction.DELETE;
import static io.github.clizco.audittrail.AuditAction.UPDATE;
import static io.github.clizco.audittrail.store.AuditEntries.entry;
import static org.assertj.core.api.Assertions.assertThat;

class InMemoryAuditStoreTest {

    private static final Instant T0 = Instant.parse("2026-10-05T14:00:00Z");

    @Test
    void find_filtersByEntityTypeAndAction() {
        InMemoryAuditStore store = new InMemoryAuditStore(100);
        store.save(entry("1", CREATE, "VEHICLE", "1", "ana", T0));
        store.save(entry("2", DELETE, "VEHICLE", "1", "ana", T0));
        store.save(entry("3", DELETE, "WORKSHOP", "1", "ana", T0));

        AuditPage page = store.find(new AuditFilter("VEHICLE", null, null, DELETE, null, null), 0, 10);

        assertThat(page.items()).extracting("id").containsExactly("2");
        assertThat(page.total()).isEqualTo(1);
    }

    @Test
    void find_returnsNewestFirstAndPaginates() {
        InMemoryAuditStore store = new InMemoryAuditStore(100);
        for (int i = 1; i <= 5; i++) {
            store.save(entry(String.valueOf(i), UPDATE, "VEHICLE", "1", "ana", T0.plusSeconds(i)));
        }

        AuditPage first = store.find(AuditFilter.all(), 0, 2);
        AuditPage second = store.find(AuditFilter.all(), 1, 2);

        assertThat(first.items()).extracting("id").containsExactly("5", "4");
        assertThat(second.items()).extracting("id").containsExactly("3", "2");
        assertThat(first.total()).isEqualTo(5);
        assertThat(first.page()).isZero();
        assertThat(first.size()).isEqualTo(2);
    }

    @Test
    void save_evictsOldestBeyondLimit() {
        InMemoryAuditStore store = new InMemoryAuditStore(2);
        store.save(entry("1", CREATE, "VEHICLE", "1", "ana", T0));
        store.save(entry("2", CREATE, "VEHICLE", "2", "ana", T0.plusSeconds(1)));
        store.save(entry("3", CREATE, "VEHICLE", "3", "ana", T0.plusSeconds(2)));

        AuditPage page = store.find(AuditFilter.all(), 0, 10);

        assertThat(page.total()).isEqualTo(2);
        assertThat(page.items()).extracting("id").containsExactly("3", "2");
    }

    @Test
    void find_filtersByTimeRange_fromInclusive_toExclusive() {
        InMemoryAuditStore store = new InMemoryAuditStore(100);
        store.save(entry("1", CREATE, "VEHICLE", "1", "ana", T0));
        store.save(entry("2", CREATE, "VEHICLE", "2", "ana", T0.plusSeconds(10)));
        store.save(entry("3", CREATE, "VEHICLE", "3", "ana", T0.plusSeconds(20)));

        AuditPage page = store.find(new AuditFilter(null, null, null, null, T0.plusSeconds(10), T0.plusSeconds(20)), 0, 10);

        assertThat(page.items()).extracting("id").containsExactly("2");
    }

    @Test
    void find_filtersByEntityIdAndActor() {
        InMemoryAuditStore store = new InMemoryAuditStore(100);
        store.save(entry("1", UPDATE, "VEHICLE", "7", "ana", T0));
        store.save(entry("2", UPDATE, "VEHICLE", "7", "bob", T0));
        store.save(entry("3", UPDATE, "VEHICLE", "8", "ana", T0));

        AuditPage page = store.find(new AuditFilter(null, "7", "ana", null, null, null), 0, 10);

        assertThat(page.items()).extracting("id").containsExactly("1");
    }
}
