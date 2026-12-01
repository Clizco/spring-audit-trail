package io.github.clizco.audittrail.context;

import io.github.clizco.audittrail.AuditActor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.assertj.core.api.Assertions.assertThat;

class AuditContextCapturerTest {

    @AfterEach
    void clear() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void capturesRequestAndActor() {
        MockHttpServletRequest request = new MockHttpServletRequest("PUT", "/vehicles/42");
        request.setQueryString("x=1");
        request.setRemoteAddr("203.0.113.10");
        request.addHeader("User-Agent", "test");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        AuditContext context = new AuditContextCapturer(() -> new AuditActor("7", "ana")).capture();

        assertThat(context).isEqualTo(
                new AuditContext(new AuditActor("7", "ana"), "PUT", "/vehicles/42", "203.0.113.10", "test"));
    }

    @Test
    void blankRequestValues_areRecordedAsNull() {
        // Spring's test framework binds an empty MockHttpServletRequest to every test thread.
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));

        assertThat(new AuditContextCapturer(null).capture()).isEqualTo(AuditContext.system());
    }

    @Test
    void withoutRequestOrResolver_isSystem() {
        assertThat(new AuditContextCapturer(null).capture()).isEqualTo(AuditContext.system());
    }

    @Test
    void requestWithoutAuthenticatedActor_usesSystemActor() {
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest("POST", "/vehicles")));

        AuditContext context = new AuditContextCapturer(() -> null).capture();

        assertThat(context.actor()).isEqualTo(AuditActor.system());
        assertThat(context.method()).isEqualTo("POST");
    }

    @Test
    void resolverFailure_fallsBackToSystem() {
        AuditContext context = new AuditContextCapturer(() -> {
            throw new IllegalStateException("boom");
        }).capture();

        assertThat(context.actor()).isEqualTo(AuditActor.system());
    }
}
