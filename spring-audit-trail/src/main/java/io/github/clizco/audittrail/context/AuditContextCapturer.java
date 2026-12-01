package io.github.clizco.audittrail.context;

import io.github.clizco.audittrail.AuditActor;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.util.ClassUtils;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Captures the {@link AuditContext} of the current thread. Must run on the thread making the change, because both
 * the request and the security context are thread-bound.
 */
public class AuditContextCapturer {

    private static final Log log = LogFactory.getLog(AuditContextCapturer.class);
    private static final boolean WEB_PRESENT = ClassUtils.isPresent(
            "org.springframework.web.context.request.ServletRequestAttributes", AuditContextCapturer.class.getClassLoader())
            && ClassUtils.isPresent("jakarta.servlet.http.HttpServletRequest", AuditContextCapturer.class.getClassLoader());

    private final AuditActorResolver resolver;

    /** @param resolver resolves the actor; may be {@code null} */
    public AuditContextCapturer(AuditActorResolver resolver) {
        this.resolver = resolver;
    }

    public AuditContext capture() {
        AuditActor actor = resolveActor();
        if (WEB_PRESENT) {
            AuditContext web = Web.capture(actor);
            if (web != null) {
                return web;
            }
        }
        return new AuditContext(actor, null, null, null, null);
    }

    private AuditActor resolveActor() {
        if (resolver == null) {
            return AuditActor.system();
        }
        try {
            AuditActor actor = resolver.resolve();
            return actor == null ? AuditActor.system() : actor;
        }
        catch (RuntimeException ex) {
            log.warn("Could not resolve audit actor, using SYSTEM", ex);
            return AuditActor.system();
        }
    }

    /** Isolated so servlet classes are only loaded when present. */
    private static final class Web {

        static AuditContext capture(AuditActor actor) {
            RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
            if (!(attributes instanceof ServletRequestAttributes servlet)) {
                return null;
            }
            HttpServletRequest request = servlet.getRequest();
            String method = request.getMethod();
            if (method == null || method.isBlank()) {
                // Not a real HTTP request (for example the placeholder Spring's test framework binds).
                return null;
            }
            return new AuditContext(actor, request.getMethod(), request.getRequestURI(), request.getRemoteAddr(),
                    request.getHeader("User-Agent"));
        }
    }
}
