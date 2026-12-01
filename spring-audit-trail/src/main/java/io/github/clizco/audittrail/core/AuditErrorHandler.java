package io.github.clizco.audittrail.core;

import java.util.List;

import io.github.clizco.audittrail.AuditEntry;
import org.apache.commons.logging.LogFactory;

/** Receives storage failures. Auditing never breaks the business transaction. */
@FunctionalInterface
public interface AuditErrorHandler {

    void onError(Throwable error, List<AuditEntry> entries);

    /** Default handler: logs a warning. */
    static AuditErrorHandler logging() {
        return (error, entries) -> LogFactory.getLog(AuditErrorHandler.class)
                .warn("Could not write " + entries.size() + " audit entries", error);
    }
}
