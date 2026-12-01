package io.github.clizco.audittrail.context;

import io.github.clizco.audittrail.AuditActor;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** Uses the authenticated Spring Security principal as the actor. */
public class SecurityActorResolver implements AuditActorResolver {

    @Override
    public AuditActor resolve() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return null;
        }
        return new AuditActor(auth.getName(), auth.getName());
    }
}
