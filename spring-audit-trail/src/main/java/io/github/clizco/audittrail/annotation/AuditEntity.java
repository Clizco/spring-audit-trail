package io.github.clizco.audittrail.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Overrides the entity type written to the audit trail (default: class name in UPPER_SNAKE_CASE). */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface AuditEntity {

    /** The entity type, e.g. {@code "EXIT_ORDER"}. */
    String value();
}
