package io.github.clizco.audittrail.support;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.github.clizco.audittrail.annotation.AuditEntity;

/** Derives entity types and readable entity names. */
public final class EntityNames {

    private EntityNames() {
    }

    /** {@code @AuditEntity} value, or the simple class name in UPPER_SNAKE_CASE ({@code HTTPClient} → {@code HTTP_CLIENT}). */
    public static String typeOf(Class<?> entityClass) {
        AuditEntity annotation = entityClass.getAnnotation(AuditEntity.class);
        if (annotation != null) {
            return annotation.value();
        }
        return entityClass.getSimpleName()
                .replaceAll("([A-Z]+)([A-Z][a-z])", "$1_$2")
                .replaceAll("([a-z0-9])([A-Z])", "$1_$2")
                .toUpperCase(Locale.ROOT);
    }

    /** The first non-null value among {@code nameKeys}, or {@code null}. */
    public static String nameOf(Map<String, Object> state, List<String> nameKeys) {
        for (String key : nameKeys) {
            Object value = state.get(key);
            if (value != null) {
                return value.toString();
            }
        }
        return null;
    }
}
