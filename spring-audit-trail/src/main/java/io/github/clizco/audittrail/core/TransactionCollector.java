package io.github.clizco.audittrail.core;

import java.time.Clock;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Groups the changes of one Spring transaction and hands them to the {@link AuditWriter} only after the commit.
 * A rollback discards them. Changes made with no Spring transaction synchronization active (for example a plain
 * {@code EntityManager} with its own resource-local transaction) are written immediately.
 */
public class TransactionCollector {

    private final AuditWriter writer;

    private final Clock clock;

    public TransactionCollector(AuditWriter writer, Clock clock) {
        this.writer = writer;
        this.clock = clock;
    }

    public void collect(PendingChange change) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            ChangeBuffer single = new ChangeBuffer();
            single.add(change);
            writer.write(single.drain(clock));
            return;
        }
        ChangeBuffer buffer = (ChangeBuffer) TransactionSynchronizationManager.getResource(this);
        if (buffer == null) {
            buffer = new ChangeBuffer();
            TransactionSynchronizationManager.bindResource(this, buffer);
            TransactionSynchronizationManager.registerSynchronization(new BufferSynchronization(buffer));
        }
        buffer.add(change);
    }

    /**
     * Ties one buffer to one transaction. Like Spring's own resource holders, the buffer is unbound while its
     * transaction is suspended (for example by {@code REQUIRES_NEW}), so an inner transaction gets its own buffer
     * and is written or discarded according to its own outcome.
     */
    private final class BufferSynchronization implements TransactionSynchronization {

        private final ChangeBuffer buffer;

        BufferSynchronization(ChangeBuffer buffer) {
            this.buffer = buffer;
        }

        @Override
        public void suspend() {
            TransactionSynchronizationManager.unbindResourceIfPossible(TransactionCollector.this);
        }

        @Override
        public void resume() {
            TransactionSynchronizationManager.bindResource(TransactionCollector.this, buffer);
        }

        @Override
        public void afterCompletion(int status) {
            if (TransactionSynchronizationManager.getResource(TransactionCollector.this) == buffer) {
                TransactionSynchronizationManager.unbindResource(TransactionCollector.this);
            }
            if (status == STATUS_COMMITTED && !buffer.isEmpty()) {
                writer.write(buffer.drain(clock));
            }
        }
    }
}
