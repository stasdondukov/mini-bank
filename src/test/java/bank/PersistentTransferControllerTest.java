package bank;

import bank.adapters.jdbc.JdbcAccountRepository;
import bank.application.BlockedAccountRegistry;
import bank.domain.AccountNumber;
import bank.domain.TransactionStatus;
import bank.domain.TransactionType;
import bank.ports.TransactionHistory;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfEnvironmentVariable(named = "BANK_JDBC_TESTS", matches = "true")
class PersistentTransferControllerTest extends PostgresIntegrationTest {
    private final HttpClient client = HttpClient.newHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void commitsSuccessfulTransferAndRollsBackFailures() throws Exception {
        try (var context = startBank()) {
            String url = baseUrl(context);
            String from = createAccount(url, "Ivan", "1000.25");
            String to = createAccount(url, "Anna", "500");
            var response = send(transfer(url, from, to, "200.25"));

            assertEquals(200, response.statusCode());
            JsonNode result = mapper.readTree(response.body());
            assertEquals(from, result.get("from").asText());
            assertEquals(to, result.get("to").asText());
            assertEquals(200.25, result.get("amount").asDouble());
            assertEquals("SUCCESS", result.get("status").asText());

            var journal = context.getBean(TransactionHistory.class);
            var successful = journal.findAll();
            assertEquals(1, successful.size());
            var operation = successful.getFirst();
            assertEquals(operation.id().longValue(), result.get("id").asLong());
            assertEquals(TransactionType.TRANSFER, operation.type());
            assertEquals(TransactionStatus.SUCCESS, operation.status());
            assertEquals(new BigDecimal("200.25"), operation.amountDecimal());

            assertBalances(from, to, "800.00", "700.25");
            assertEquals(409, send(transfer(url, from, to, "800.01")).statusCode());
            assertEquals(404, send(transfer(url, "9999999999", to, "10")).statusCode());
            assertEquals(404, send(transfer(url, from, "9999999999", "10")).statusCode());
            assertEquals(400, send(transfer(url, from, from, "10")).statusCode());
            assertEquals(400, send(transfer(url, from, to, "50000.01")).statusCode());
            for (String amount : List.of("0", "-1", "1.001", "null")) {
                assertEquals(400, send(transfer(url, from, to, amount)).statusCode());
            }
            assertEquals(400, send(transfer(url, "bad", to, "10")).statusCode());

            var blocked = context.getBean(BlockedAccountRegistry.class);
            blocked.block(new AccountNumber(from));
            assertEquals(409, send(transfer(url, from, to, "10")).statusCode());
            blocked.unblock(new AccountNumber(from));

            String closed = createAccount(url, "Petr", "0");
            assertTrue(context.getBean(BankService.class).closeAccount(new AccountNumber(closed)));
            assertEquals(404, send(transfer(url, from, closed, "10")).statusCode());
            assertBalances(from, to, "800.00", "700.25");
            assertEquals(successful, journal.findAll());

            try (var connection = scoped.getConnection(); var statement = connection.createStatement()) {
                statement.execute("ALTER TABLE transactions ADD CONSTRAINT reject_transfer CHECK (FALSE) NOT VALID");
            }
            assertEquals(500, send(transfer(url, from, to, "10")).statusCode());
            assertBalances(from, to, "800.00", "700.25");
            assertEquals(successful, journal.findAll());
        }
    }

    @Test
    void concurrentTransfersCannotSpendTheSameBalanceTwice() throws Exception {
        try (var context = startBank()) {
            String url = baseUrl(context);
            String from = createAccount(url, "Ivan", "1000");
            String to = createAccount(url, "Anna", "500");
            HttpRequest request = transfer(url, from, to, "700");
            var first = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
            var second = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());

            List<Integer> statuses = Stream.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS))
                .map(HttpResponse::statusCode)
                .sorted()
                .toList();

            assertEquals(List.of(200, 409), statuses);
            assertBalances(from, to, "300.00", "1200.00");
            assertEquals(1, context.getBean(TransactionHistory.class).findAll().size());
        }
    }

    private ConfigurableApplicationContext startBank() {
        PGSimpleDataSource database = (PGSimpleDataSource) scoped;
        return SpringApplication.run(MiniBankApplication.class,
            "--spring.profiles.active=postgres",
            "--server.port=0",
            "--spring.datasource.url=" + database.getURL(),
            "--spring.datasource.username=" + database.getUser(),
            "--spring.datasource.password=" + database.getPassword());
    }

    private String baseUrl(ConfigurableApplicationContext context) {
        return "http://127.0.0.1:" + context.getEnvironment().getRequiredProperty("local.server.port");
    }

    private String createAccount(String url, String owner, String balance) throws Exception {
        HttpResponse<String> response = send(post(url + "/api/accounts", """
            {"owner":"%s","type":"DEBIT","initialBalance":%s}
            """.formatted(owner, balance)));
        assertEquals(201, response.statusCode());
        return mapper.readTree(response.body()).get("number").asText();
    }

    private HttpRequest transfer(String url, String from, String to, String amount) {
        return post(url + "/api/transfers", """
            {"fromId":"%s","toId":"%s","amount":%s}
            """.formatted(from, to, amount));
    }

    private HttpRequest post(String url, String body) {
        return HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofSeconds(10))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build();
    }

    private HttpResponse<String> send(HttpRequest request) throws Exception {
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private void assertBalances(String from, String to, String expectedFrom, String expectedTo) {
        var accounts = new JdbcAccountRepository(scoped);
        assertEquals(new BigDecimal(expectedFrom),
            accounts.findById(new AccountNumber(from)).orElseThrow().getBalanceDecimal());
        assertEquals(new BigDecimal(expectedTo),
            accounts.findById(new AccountNumber(to)).orElseThrow().getBalanceDecimal());
    }
}
