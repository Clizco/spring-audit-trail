package io.github.clizco.audittrail.context;

import io.github.clizco.audittrail.AuditActor;

/** Resolves who is making the current change. Return {@code null} when unknown. */
@FunctionalInterface
public interface AuditActorResolver {

    AuditActor resolve();
}
