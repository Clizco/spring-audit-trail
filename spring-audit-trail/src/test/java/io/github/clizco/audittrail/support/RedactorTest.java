package io.github.clizco.audittrail.support;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RedactorTest {

    private final Redactor defaults = new Redactor(List.of());

    @Test
    void redactsKeysContainingADefaultWord() {
        assertThat(defaults.isRedacted("user_password")).isTrue();
    }

    @Test
    void matchingIsCaseInsensitive() {
        assertThat(defaults.isRedacted("APIKEY")).isTrue();
    }

    @Test
    void keepsOrdinaryKeys() {
        assertThat(defaults.isRedacted("status")).isFalse();
    }

    @Test
    void extraKeysAreAddedToTheDefaults() {
        Redactor redactor = new Redactor(List.of("iban"));
        assertThat(redactor.isRedacted("ibanNumber")).isTrue();
        assertThat(redactor.isRedacted("refreshToken")).isTrue();
    }

    @Test
    void defaultsMatchTheNpmPackage() {
        assertThat(Redactor.DEFAULTS).containsExactly("password", "passwd", "token", "accessToken",
                "refreshToken", "secret", "authorization", "apiKey");
    }
}
