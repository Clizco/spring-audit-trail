package io.github.clizco.audittrail.context;

import java.util.List;

import io.github.clizco.audittrail.AuditActor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;

class SecurityActorResolverTest {

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void anonymous_isUnknown() {
        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken("key", "anonymousUser",
                AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));

        assertThat(new SecurityActorResolver().resolve()).isNull();
    }

    @Test
    void authenticatedUser_isTheActor() {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated("ana", null, List.of()));

        assertThat(new SecurityActorResolver().resolve()).isEqualTo(new AuditActor("ana", "ana"));
    }

    @Test
    void noAuthentication_isUnknown() {
        assertThat(new SecurityActorResolver().resolve()).isNull();
    }
}
