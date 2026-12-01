package io.github.clizco.audittrail.example;

import io.github.clizco.audittrail.AuditAction;
import io.github.clizco.audittrail.store.AuditFilter;
import io.github.clizco.audittrail.store.AuditPage;
import io.github.clizco.audittrail.store.AuditQueryStore;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Read side of the audit trail: who changed what, filterable and paged, newest first. */
@RestController
public class AuditLogController {

    private static final int MAX_PAGE_SIZE = 100;

    private final AuditQueryStore store;

    public AuditLogController(AuditQueryStore store) {
        this.store = store;
    }

    @GetMapping("/audit-logs")
    public AuditPage find(@RequestParam(required = false) String entityType,
            @RequestParam(required = false) String entityId, @RequestParam(required = false) String actorId,
            @RequestParam(required = false) AuditAction action, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        AuditFilter filter = new AuditFilter(entityType, entityId, actorId, action, null, null);
        return store.find(filter, Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE_SIZE));
    }
}
