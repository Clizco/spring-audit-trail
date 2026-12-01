package io.github.clizco.audittrail.context;

import io.github.clizco.audittrail.AuditActor;

/** Who made a change and, inside an HTTP request, from where. */
public record AuditContext(AuditActor actor, String method, String path, String ip, String userAgent) {

    /** Context outside an HTTP request: actor {@code SYSTEM}, no HTTP details. */
    public static AuditContext system() {
        return new AuditContext(AuditActor.system(), null, null, null, null);
    }
}
