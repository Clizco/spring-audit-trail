package io.github.clizco.audittrail.it;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import io.github.clizco.audittrail.AuditAction;
import io.github.clizco.audittrail.AuditActor;
import io.github.clizco.audittrail.it.TestApplication.Vehicle;
import io.github.clizco.audittrail.it.TestApplication.VehicleRepository;
import io.github.clizco.audittrail.store.AuditFilter;
import io.github.clizco.audittrail.store.AuditQueryStore;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = { "audit-trail.async=false", "audit-trail.store=memory" })
@Import(AuditTrailWebIntegrationTest.WebConfig.class)
class AuditTrailWebIntegrationTest {

    @TestConfiguration
    static class WebConfig {

        @Bean
        SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
            return http.authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                    .httpBasic(Customizer.withDefaults())
                    .csrf(csrf -> csrf.disable())
                    .build();
        }

        @Bean
        InMemoryUserDetailsManager users() {
            return new InMemoryUserDetailsManager(
                    User.withUsername("ana").password("{noop}ana-password").roles("USER").build());
        }

        @Bean
        StatusController statusController(VehicleRepository vehicles) {
            return new StatusController(vehicles);
        }
    }

    @RestController
    static class StatusController {

        private final VehicleRepository vehicles;

        StatusController(VehicleRepository vehicles) {
            this.vehicles = vehicles;
        }

        @PutMapping("/vehicles/{id}/status")
        @Transactional
        public void update(@PathVariable Long id, @RequestBody String status) {
            vehicles.findById(id).orElseThrow().setStatus(status);
        }
    }

    @LocalServerPort
    int port;

    @Autowired
    VehicleRepository vehicles;

    @Autowired
    AuditQueryStore store;

    @Test
    void entryCarriesActorAndRequest() throws Exception {
        Vehicle vehicle = vehicles.save(new Vehicle("WEB-001", "available", "Santander", null));
        String auth = Base64.getEncoder().encodeToString("ana:ana-password".getBytes(StandardCharsets.UTF_8));

        HttpResponse<String> response = HttpClient.newHttpClient().send(HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/vehicles/" + vehicle.getId() + "/status"))
                .header("Authorization", "Basic " + auth)
                .header("User-Agent", "audit-test")
                .header("Content-Type", "text/plain")
                .PUT(HttpRequest.BodyPublishers.ofString("in_workshop"))
                .build(), HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(store.find(new AuditFilter("VEHICLE", String.valueOf(vehicle.getId()), null, AuditAction.UPDATE,
                null, null), 0, 10).items()).singleElement().satisfies(e -> {
                    assertThat(e.actor()).isEqualTo(new AuditActor("ana", "ana"));
                    assertThat(e.method()).isEqualTo("PUT");
                    assertThat(e.path()).isEqualTo("/vehicles/" + vehicle.getId() + "/status");
                    assertThat(e.ip()).isNotBlank();
                    assertThat(e.userAgent()).isEqualTo("audit-test");
                });
    }
}
