package io.github.clizco.audittrail.hibernate;

import jakarta.persistence.EntityManagerFactory;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.EventType;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;

/** Appends the {@link AuditEventListener} to every Hibernate-backed {@link EntityManagerFactory} in the context. */
public class AuditListenerRegistrar implements SmartInitializingSingleton {

    private final ObjectProvider<EntityManagerFactory> factories;

    private final AuditEventListener listener;

    public AuditListenerRegistrar(ObjectProvider<EntityManagerFactory> factories, AuditEventListener listener) {
        this.factories = factories;
        this.listener = listener;
    }

    @Override
    public void afterSingletonsInstantiated() {
        factories.orderedStream().forEach(factory -> {
            EventListenerRegistry registry = factory.unwrap(SessionFactoryImplementor.class)
                .getEventListenerRegistry();
            registry.appendListeners(EventType.POST_INSERT, listener);
            registry.appendListeners(EventType.POST_UPDATE, listener);
            registry.appendListeners(EventType.POST_DELETE, listener);
        });
    }
}
