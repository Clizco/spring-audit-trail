package io.github.clizco.audittrail.core;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import io.github.clizco.audittrail.AuditEntry;
import io.github.clizco.audittrail.store.AuditStore;
import org.springframework.beans.factory.DisposableBean;

/**
 * Hands entries to the {@link AuditStore}. Asynchronous by default, on one daemon thread with a bounded queue;
 * {@link #write} never throws. On shutdown, pending entries are drained for up to {@code shutdownTimeout}.
 */
public class AuditWriter implements DisposableBean {

    private final AuditStore store;
    private final AuditErrorHandler onError;
    private final ThreadPoolExecutor executor;
    private final Duration shutdownTimeout;

    public AuditWriter(AuditStore store, AuditErrorHandler onError, boolean async, int queueCapacity,
            Duration shutdownTimeout) {
        this.store = store;
        this.onError = onError;
        this.shutdownTimeout = shutdownTimeout;
        this.executor = async ? new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(queueCapacity), runnable -> {
                    Thread thread = new Thread(runnable, "audit-trail-writer");
                    thread.setDaemon(true);
                    return thread;
                }) : null;
    }

    public void write(List<AuditEntry> entries) {
        if (entries.isEmpty()) {
            return;
        }
        if (executor == null) {
            save(entries);
            return;
        }
        try {
            executor.execute(() -> save(entries));
        }
        catch (RejectedExecutionException ex) {
            report(ex, entries);
        }
    }

    private void save(List<AuditEntry> entries) {
        try {
            store.saveAll(entries);
        }
        catch (Throwable ex) {
            report(ex, entries);
        }
    }

    private void report(Throwable error, List<AuditEntry> entries) {
        try {
            onError.onError(error, entries);
        }
        catch (Throwable ignored) {
            // The error handler must never break the caller either.
        }
    }

    @Override
    public void destroy() throws InterruptedException {
        if (executor != null) {
            executor.shutdown();
            executor.awaitTermination(shutdownTimeout.toMillis(), TimeUnit.MILLISECONDS);
        }
    }
}
