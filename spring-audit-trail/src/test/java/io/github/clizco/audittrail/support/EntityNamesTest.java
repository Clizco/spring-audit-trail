package io.github.clizco.audittrail.support;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.clizco.audittrail.annotation.AuditEntity;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EntityNamesTest {

    static class ExitOrder {}
    static class Vehicle {}
    static class HTTPClient {}
    @AuditEntity("CUSTOM")
    static class Annotated {}

    @Test
    void typeIsUpperSnakeCaseOfTheClassName() {
        assertThat(EntityNames.typeOf(ExitOrder.class)).isEqualTo("EXIT_ORDER");
        assertThat(EntityNames.typeOf(Vehicle.class)).isEqualTo("VEHICLE");
    }

    @Test
    void typeHandlesAcronyms() {
        assertThat(EntityNames.typeOf(HTTPClient.class)).isEqualTo("HTTP_CLIENT");
    }

    @Test
    void annotationOverridesType() {
        assertThat(EntityNames.typeOf(Annotated.class)).isEqualTo("CUSTOM");
    }

    @Test
    void nameUsesTheFirstMatchingKeyInOrder() {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("plate", "ABC-123");
        state.put("name", "Truck");
        state.put("title", "Big truck");
        assertThat(EntityNames.nameOf(state, List.of("name", "title"))).isEqualTo("Truck");
    }

    @Test
    void nameIsNullWhenNoKeyMatches() {
        assertThat(EntityNames.nameOf(Map.of("status", "x"), List.of("name"))).isNull();
    }

    @Test
    void nameSkipsNullValues() {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("name", null);
        state.put("email", "ana@example.com");
        assertThat(EntityNames.nameOf(state, List.of("name", "email"))).isEqualTo("ana@example.com");
    }
}
