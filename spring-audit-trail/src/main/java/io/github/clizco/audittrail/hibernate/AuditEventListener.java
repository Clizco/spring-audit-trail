package io.github.clizco.audittrail.hibernate;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import io.github.clizco.audittrail.AuditAction;
import io.github.clizco.audittrail.annotation.AuditIgnore;
import io.github.clizco.audittrail.context.AuditContextCapturer;
import io.github.clizco.audittrail.core.AuditErrorHandler;
import io.github.clizco.audittrail.core.PendingChange;
import io.github.clizco.audittrail.core.TransactionCollector;
import io.github.clizco.audittrail.support.EntityNames;
import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.hibernate.event.spi.PostDeleteEvent;
import org.hibernate.event.spi.PostDeleteEventListener;
import org.hibernate.event.spi.PostInsertEvent;
import org.hibernate.event.spi.PostInsertEventListener;
import org.hibernate.event.spi.PostUpdateEvent;
import org.hibernate.event.spi.PostUpdateEventListener;
import org.hibernate.persister.entity.EntityPersister;

/**
 * Hibernate post-insert/update/delete listener. It runs during the flush, on the thread that changed the entity,
 * so the request context and the authenticated user are captured there; the entries are written by the
 * {@link TransactionCollector} once the transaction commits.
 */
public class AuditEventListener implements PostInsertEventListener, PostUpdateEventListener, PostDeleteEventListener {

    private final StateExtractor extractor;

    private final AuditContextCapturer capturer;

    private final TransactionCollector collector;

    private final List<String> nameKeys;

    private final Set<String> excludedTypes;

    private final AuditErrorHandler errorHandler;

    public AuditEventListener(StateExtractor extractor, AuditContextCapturer capturer, TransactionCollector collector,
            List<String> nameKeys, Collection<String> excludedTypes, AuditErrorHandler errorHandler) {
        this.errorHandler = errorHandler;
        this.extractor = extractor;
        this.capturer = capturer;
        this.collector = collector;
        this.nameKeys = List.copyOf(nameKeys);
        this.excludedTypes = excludedTypes.stream()
            .map(type -> type.trim().toUpperCase(Locale.ROOT))
            .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public void onPostInsert(PostInsertEvent event) {
        record(AuditAction.CREATE, event.getPersister(), event.getId(), null, event.getState(), event.getSession());
    }

    @Override
    public void onPostUpdate(PostUpdateEvent event) {
        record(AuditAction.UPDATE, event.getPersister(), event.getId(), event.getOldState(), event.getState(),
                event.getSession());
    }

    @Override
    public void onPostDelete(PostDeleteEvent event) {
        record(AuditAction.DELETE, event.getPersister(), event.getId(), event.getDeletedState(), null,
                event.getSession());
    }

    @Override
    public boolean requiresPostCommitHandling(EntityPersister persister) {
        return false;
    }

    private void record(AuditAction action, EntityPersister persister, Object id, Object[] oldState,
            Object[] newState, SharedSessionContractImplementor session) {
        try {
            doRecord(action, persister, id, oldState, newState, session);
        }
        catch (RuntimeException ex) {
            // Runs inside the flush: an audit failure must never roll back the application's transaction.
            try {
                errorHandler.onError(ex, List.of());
            }
            catch (RuntimeException ignored) {
                // The error handler itself failed; nothing else can be done here.
            }
        }
    }

    private void doRecord(AuditAction action, EntityPersister persister, Object id, Object[] oldState,
            Object[] newState, SharedSessionContractImplementor session) {
        Class<?> entityClass = persister.getMappedClass();
        if (entityClass.isAnnotationPresent(AuditIgnore.class)) {
            return;
        }
        String type = EntityNames.typeOf(entityClass);
        if (excludedTypes.contains(type)) {
            return;
        }
        Map<String, Object> before = extractor.extract(persister, oldState, session);
        Map<String, Object> after = extractor.extract(persister, newState, session);
        String name = EntityNames.nameOf((after != null) ? after : before, nameKeys);
        collector.collect(new PendingChange(action, type, String.valueOf(id), before, after, name,
                capturer.capture()));
    }
}
