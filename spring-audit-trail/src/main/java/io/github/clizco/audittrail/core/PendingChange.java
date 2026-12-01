package io.github.clizco.audittrail.core;

import java.util.Map;

import io.github.clizco.audittrail.AuditAction;
import io.github.clizco.audittrail.context.AuditContext;

/**
 * One raw change seen during a transaction. States are already flattened and redacted.
 *
 * @param oldState state before the change, {@code null} for CREATE
 * @param newState state after the change, {@code null} for DELETE
 */
public record PendingChange(AuditAction action, String entityType, String entityId, Map<String, Object> oldState,
        Map<String, Object> newState, String entityName, AuditContext context) {
}
