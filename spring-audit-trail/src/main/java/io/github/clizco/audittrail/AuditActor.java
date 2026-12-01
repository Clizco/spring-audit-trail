package io.github.clizco.audittrail;

/**
 * Who made a change.
 *
 * @param id   stable identifier of the actor, {@code "SYSTEM"} when unknown
 * @param name readable name, may be {@code null}
 */
public record AuditActor(String id, String name) {

    public static final String SYSTEM_ID = "SYSTEM";

    /** The actor used outside an HTTP request or without authentication. */
    public static AuditActor system() {
        return new AuditActor(SYSTEM_ID, null);
    }
}
