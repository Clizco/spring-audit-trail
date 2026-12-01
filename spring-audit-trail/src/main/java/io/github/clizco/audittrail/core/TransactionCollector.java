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
            ChangeBuffer created = new ChangeBuffer();
            TransactionSynchronizationManager.bindResource(this, created);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {

                @Override
                public void afterCompletion(int status) {
                    TransactionSynchronizationManager.unbindResourceIfPossible(TransactionCollector.this);
                    if (status == STATUS_COMMITTED && !created.isEmpty()) {
                        writer.write(created.drain(clock));
                    }
                }
            });
            buffer = created;
        }
        buffer.add(change);
    }
}
