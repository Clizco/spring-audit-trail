package io.github.clizco.audittrail.hibernate;

import java.lang.reflect.Field;
import java.time.Instant;
import java.time.temporal.TemporalAccessor;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import io.github.clizco.audittrail.annotation.AuditIgnore;
import io.github.clizco.audittrail.support.Redactor;
import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.hibernate.persister.entity.EntityPersister;
import org.hibernate.proxy.HibernateProxy;
import org.hibernate.type.CollectionType;
import org.hibernate.type.ComponentType;
import org.hibernate.type.EntityType;
import org.hibernate.type.Type;

/**
 * Turns a Hibernate state array into a flat, JSON-friendly map. Collections, {@link AuditIgnore} fields and
 * redacted keys are left out; embeddables are flattened as {@code prefix.child}; associations are recorded by id
 * only, and lazy proxies are never initialized.
 */
public class StateExtractor {

    private final Redactor redactor;

    private final Map<Class<?>, Set<String>> ignoredFields = new ConcurrentHashMap<>();

    public StateExtractor(Redactor redactor) {
        this.redactor = redactor;
    }

    public Map<String, Object> extract(EntityPersister persister, Object[] state,
            SharedSessionContractImplementor session) {
        if (state == null) {
            return null;
        }
        Set<String> ignored = ignoredFieldsOf(persister.getMappedClass());
        String[] names = persister.getPropertyNames();
        Type[] types = persister.getPropertyTypes();
        Map<String, Object> result = new LinkedHashMap<>();
        for (int i = 0; i < names.length; i++) {
            if (!ignored.contains(names[i])) {
                put(result, names[i], types[i], state[i], session);
            }
        }
        return result;
    }

    private void put(Map<String, Object> result, String key, Type type, Object value,
            SharedSessionContractImplementor session) {
        if (type instanceof CollectionType || redactor.isRedacted(key)) {
            return;
        }
        if (type instanceof ComponentType component) {
            String[] names = component.getPropertyNames();
            Type[] subtypes = component.getSubtypes();
            Set<String> ignored = ignoredFieldsOf(component.getReturnedClass());
            Object[] values = (value == null) ? new Object[names.length] : component.getPropertyValues(value);
            for (int i = 0; i < names.length; i++) {
                if (!ignored.contains(names[i])) {
                    put(result, key + "." + names[i], subtypes[i], values[i], session);
                }
            }
            return;
        }
        if (type instanceof EntityType entityType) {
            result.put(key, associationId(entityType, value, session));
            return;
        }
        if (value == null || !(value instanceof Object[] || value.getClass().isArray())) {
            result.put(key, toJsonValue(value));
        }
    }

    private static String associationId(EntityType type, Object value, SharedSessionContractImplementor session) {
        if (value == null) {
            return null;
        }
        if (value instanceof HibernateProxy proxy) {
            return String.valueOf(proxy.getHibernateLazyInitializer().getIdentifier());
        }
        if (!type.getReturnedClass().isInstance(value)) {
            // Some state arrays already carry the foreign key value.
            return String.valueOf(value);
        }
        Object id = session.getEntityPersister(type.getAssociatedEntityName(), value).getIdentifier(value, session);
        return (id == null) ? null : String.valueOf(id);
    }

    static Object toJsonValue(Object value) {
        if (value == null || value instanceof String || value instanceof Number || value instanceof Boolean) {
            return value;
        }
        if (value instanceof Enum<?> e) {
            return e.name();
        }
        if (value instanceof Date date) {
            return Instant.ofEpochMilli(date.getTime()).toString();
        }
        if (value instanceof TemporalAccessor) {
            return value.toString();
        }
        return value.toString();
    }

    private Set<String> ignoredFieldsOf(Class<?> type) {
        return ignoredFields.computeIfAbsent(type, StateExtractor::scanIgnored);
    }

    private static Set<String> scanIgnored(Class<?> type) {
        Set<String> names = new HashSet<>();
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (field.isAnnotationPresent(AuditIgnore.class)) {
                    names.add(field.getName());
                }
            }
        }
        return names.isEmpty() ? Set.of() : Collections.unmodifiableSet(names);
    }
}
