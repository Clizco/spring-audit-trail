package io.github.clizco.audittrail.core;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import io.github.clizco.audittrail.AuditAction;
import io.github.clizco.audittrail.AuditEntry;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.awaitility.Awaitility.await;

class AuditWriterTest {

    private final List<Throwable> errors = new CopyOnWriteArrayList<>();
    private final AuditErrorHandler handler = (error, entries) -> errors.add(error);

    private static AuditEntry entry() {
        return new AuditEntry(null, AuditAction.CREATE, "VEHICLE", "1", null, Map.of(), null, null, null, null, null,
                Instant.now());
    }

    @Test
    void sync_storeFailure_goesToHandler_andDoesNotThrow() throws Exception {
        AuditWriter writer = new AuditWriter(e -> {
            throw new IllegalStateException("db down");
        }, handler, false, 10, Duration.ofSeconds(1));

        assertThatCode(() -> writer.write(List.of(entry()))).doesNotThrowAnyException();
        assertThat(errors).singleElement().isInstanceOf(IllegalStateException.class);
        writer.destroy();
    }

    @Test
    void async_writesOnWriterThread() throws Exception {
        List<String> threads = new CopyOnWriteArrayList<>();
        AuditWriter writer = new AuditWriter(e -> threads.add(Thread.currentThread().getName()), handler, true, 10,
                Duration.ofSeconds(1));

        writer.write(List.of(entry()));

        await().atMost(Duration.ofSeconds(5)).until(() -> !threads.isEmpty());
        assertThat(threads).containsExactly("audit-trail-writer");
        writer.destroy();
    }

    @Test
    void async_storeFailure_goesToHandler() throws Exception {
        AuditWriter writer = new AuditWriter(e -> {
            throw new IllegalStateException("db down");
        }, handler, true, 10, Duration.ofSeconds(1));

        writer.write(List.of(entry()));

        await().atMost(Duration.ofSeconds(5)).until(() -> !errors.isEmpty());
        writer.destroy();
    }

    @Test
    void async_fullQueue_reportsRejection() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch started = new CountDownLatch(1);
        AuditWriter writer = new AuditWriter(e -> {
            started.countDown();
            awaitQuietly(release);
        }, handler, true, 1, Duration.ofSeconds(5));

        writer.write(List.of(entry()));
        started.await(5, TimeUnit.SECONDS);
        writer.write(List.of(entry()));
        writer.write(List.of(entry()));

        assertThat(errors).singleElement().isInstanceOf(RejectedExecutionException.class);
        release.countDown();
        writer.destroy();
    }

    @Test
    void destroy_drainsPendingEntries() throws Exception {
        List<AuditEntry> saved = new CopyOnWriteArrayList<>();
        AuditWriter writer = new AuditWriter(e -> {
            sleepQuietly(100);
            saved.add(e);
        }, handler, true, 10, Duration.ofSeconds(5));

        for (int i = 0; i < 5; i++) {
            writer.write(List.of(entry()));
        }
        writer.destroy();

        assertThat(saved).hasSize(5);
    }

    @Test
    void emptyList_isIgnored() throws Exception {
        List<AuditEntry> saved = new CopyOnWriteArrayList<>();
        AuditWriter writer = new AuditWriter(saved::add, handler, false, 10, Duration.ofSeconds(1));

        writer.write(List.of());

        assertThat(saved).isEmpty();
        writer.destroy();
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        }
        catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        }
        catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
