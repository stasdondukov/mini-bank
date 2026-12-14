package bank;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AccountControllerTest {
    private final HttpClient client = HttpClient.newHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void createsListsAndFindsAccounts() throws Exception {
        try (var context = SpringApplication.run(MiniBankApplication.class, "--spring.profiles.active=memory", "--server.port=0")) {
            String url = "http://127.0.0.1:" + context.getEnvironment().getRequiredProperty("local.server.port");
            assertEquals(0, mapper.readTree(get(url + "/api/accounts").body()).size());

            var first = post(url, """
                {"owner":"Ivan","type":"DEBIT","initialBalance":1000.25}
                """);
            var second = post(url, """
                {"owner":"Anna","type":"SAVINGS","initialBalance":2000}
                """);

            assertEquals(201, first.statusCode());
            assertEquals(201, second.statusCode());
            JsonNode debit = mapper.readTree(first.body());
            JsonNode savings = mapper.readTree(second.body());
            String number = debit.get("number").asText();
            assertTrue(number.matches("[0-9]{10}"));
            assertNotEquals(number, savings.get("number").asText());
            assertEquals("Ivan", debit.get("owner").asText());
            assertEquals("DebitAccount", debit.get("type").asText());
            assertEquals(1000.25, debit.get("balance").asDouble());
            assertEquals("SavingsAccount", savings.get("type").asText());

            String location = first.headers().firstValue("Location").orElseThrow();
            assertEquals("/api/accounts/" + number, location);
            var found = get(url + location);
            assertEquals(200, found.statusCode());
            assertEquals(debit, mapper.readTree(found.body()));

            var list = get(url + "/api/accounts");
            assertEquals(200, list.statusCode());
            JsonNode accounts = mapper.readTree(list.body());
            assertEquals(2, accounts.size());
            assertEquals(debit, accounts.get(0));
            assertEquals(savings, accounts.get(1));
            assertEquals(404, get(url + "/api/accounts/9999999999").statusCode());
            assertEquals(400, get(url + "/api/accounts/abc").statusCode());

            List<String> invalidRequests = List.of(
                """
                {"owner":"Ivan","type":"DEBIT","initialBalance":-10}
                """,
                """
                {"owner":"   ","type":"DEBIT","initialBalance":100}
                """,
                """
                {"owner":"Ivan","type":"DEBIT","initialBalance":1.001}
                """,
                """
                {"owner":"Ivan","type":"UNKNOWN","initialBalance":100}
                """,
                """
                {"owner":"Ivan","type":"DEBIT","initialBalance":100,"id":1}
                """,
                """
                {"owner":"Ivan","type":"DEBIT","initialBalance":100,"number":"1234567890"}
                """
            );
            for (String body : invalidRequests) {
                assertEquals(400, post(url, body).statusCode());
            }
            assertEquals(2, mapper.readTree(get(url + "/api/accounts").body()).size());
        }
    }

    private HttpResponse<String> post(String url, String body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url + "/api/accounts"))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String url) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).GET().build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
