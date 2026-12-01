package io.github.clizco.audittrail.example;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ExampleApplicationTest {

    private final HttpClient http = HttpClient.newHttpClient();

    private final JsonMapper json = JsonMapper.builder().build();

    @LocalServerPort
    int port;

    private HttpResponse<String> send(String method, String path, String body) throws Exception {
        String auth = Base64.getEncoder().encodeToString("ana:ana-password".getBytes(StandardCharsets.UTF_8));
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Authorization", "Basic " + auth)
            .header("Content-Type", "application/json");
        request.method(method, (body == null) ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body));
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void seedIsAuditedAsSystem() throws Exception {
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            JsonNode page = json.readTree(send("GET", "/audit-logs?entityType=WORKSHOP", null).body());
            assertThat(page.get("items")).isNotEmpty();
            assertThat(page.get("items").get(0).get("actor").get("id").asString()).isEqualTo("SYSTEM");
        });
    }

    @Test
    void updateAsAna_isAuditedWithActorAndDiff() throws Exception {
        JsonNode vehicles = json.readTree(send("GET", "/vehicles", null).body());
        long id = vehicles.get(0).get("id").asLong();
        String status = vehicles.get(0).get("status").asString();

        HttpResponse<String> put = send("PUT", "/vehicles/" + id,
                "{\"plate\":\"" + vehicles.get(0).get("plate").asString() + "\",\"status\":\"in_workshop\",\"mileage\":"
                        + vehicles.get(0).get("mileage").asInt() + "}");
        assertThat(put.statusCode()).isEqualTo(200);

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            JsonNode page = json.readTree(
                    send("GET", "/audit-logs?entityType=VEHICLE&entityId=" + id + "&action=UPDATE", null).body());
            assertThat(page.get("items")).hasSize(1);
            JsonNode entry = page.get("items").get(0);
            assertThat(entry.get("actor").get("id").asString()).isEqualTo("ana");
            assertThat(entry.get("method").asString()).isEqualTo("PUT");
            assertThat(entry.get("changes").get("status").get("old").asString()).isEqualTo(status);
            assertThat(entry.get("changes").get("status").get("new").asString()).isEqualTo("in_workshop");
        });
    }

    @Test
    void anonymous_isRejected() throws Exception {
        HttpResponse<String> response = http.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/audit-logs")).build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(401);
    }
}
