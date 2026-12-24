package com.supportdesk;

import com.supportdesk.ticket.Ticket;
import com.supportdesk.ticket.TicketCommentRepository;
import com.supportdesk.ticket.TicketRepository;
import com.supportdesk.user.Role;
import com.supportdesk.user.User;
import com.supportdesk.user.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end HTTP tests against a real server and database: login/session handling,
 * role-based access control and ticket ownership rules.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "app.ai.enabled=false")
class AuthAndTicketFlowIntegrationTest {

    private static final String PASSWORD = "password123";

    @LocalServerPort
    private int port;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TicketRepository ticketRepository;

    @Autowired
    private TicketCommentRepository ticketCommentRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectMapper objectMapper;

    private final HttpClient http = HttpClient.newHttpClient();
    private final List<UUID> createdTicketIds = new ArrayList<>();
    private final List<UUID> createdUserIds = new ArrayList<>();

    private User customerA;
    private User customerB;
    private User agent;

    private record HttpResult(int status, String body, HttpHeaders headers) {
    }

    private record Session(HttpClient client, String cookie) {
    }

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        customerA = createUser("cust-a-" + suffix + "@example.com", "Customer A", Role.CUSTOMER);
        customerB = createUser("cust-b-" + suffix + "@example.com", "Customer B", Role.CUSTOMER);
        agent = createUser("agent-" + suffix + "@example.com", "Test Agent", Role.AGENT);
    }

    @AfterEach
    void tearDown() {
        for (UUID ticketId : createdTicketIds) {
            ticketCommentRepository.deleteAll(
                    ticketCommentRepository.findByTicket_IdOrderByCreatedAtAscIdAsc(ticketId));
        }
        ticketRepository.deleteAllById(createdTicketIds);
        userRepository.deleteAllById(createdUserIds);
        createdTicketIds.clear();
        createdUserIds.clear();
    }

    private User createUser(String email, String fullName, Role role) {
        User saved = userRepository.save(new User(email, passwordEncoder.encode(PASSWORD), fullName, role));
        createdUserIds.add(saved.getId());
        return saved;
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    private HttpResult call(Session session, String method, String path, String json) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url(path)))
                .header("Accept", "application/json");
        if (json != null) {
            builder.header("Content-Type", "application/json");
        }
        if (session != null) {
            builder.header("Cookie", session.cookie());
        }
        builder.method(method, json == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(json));
        HttpResponse<String> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        return new HttpResult(response.statusCode(), response.body(), response.headers());
    }

    private Session login(String email) throws Exception {
        HttpResult result = call(null, "POST", "/api/auth/login",
                "{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}");
        assertThat(result.status()).isEqualTo(200);
        String setCookie = result.headers().allValues("set-cookie").stream()
                .filter(value -> value.startsWith("JSESSIONID="))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No JSESSIONID cookie in login response"));
        assertThat(setCookie).contains("HttpOnly");
        String cookie = setCookie.substring(0, setCookie.indexOf(';'));
        return new Session(HttpClient.newHttpClient(), cookie);
    }

    private JsonNode json(String body) {
        return objectMapper.readTree(body);
    }

    private String createTicketJson(String subject) {
        return "{\"subject\":\"" + subject + "\",\"description\":\"Something is not working.\"}";
    }

    private String createTicket(Session session, String subject) throws Exception {
        HttpResult result = call(session, "POST", "/api/tickets", createTicketJson(subject));
        assertThat(result.status()).isEqualTo(201);
        UUID id = UUID.fromString(json(result.body()).get("id").asString());
        createdTicketIds.add(id);
        return id.toString();
    }

    // ---------- authentication ----------

    @Test
    void unauthenticatedRequest_returns401Json() throws Exception {
        HttpResult result = call(null, "GET", "/api/tickets", null);

        assertThat(result.status()).isEqualTo(401);
        JsonNode body = json(result.body());
        assertThat(body.get("status").asInt()).isEqualTo(401);
        assertThat(body.get("message").asString()).isEqualTo("Authentication required");
        assertThat(body.get("path").asString()).isEqualTo("/api/tickets");
    }

    @Test
    void login_wrongPassword_returns401WithGenericMessage() throws Exception {
        HttpResult result = call(null, "POST", "/api/auth/login",
                "{\"email\":\"" + customerA.getEmail() + "\",\"password\":\"wrong-password\"}");

        assertThat(result.status()).isEqualTo(401);
        assertThat(json(result.body()).get("message").asString()).isEqualTo("Invalid email or password");
    }

    @Test
    void login_invalidBody_returns400WithFieldErrors() throws Exception {
        HttpResult result = call(null, "POST", "/api/auth/login",
                "{\"email\":\"not-an-email\",\"password\":\"\"}");

        assertThat(result.status()).isEqualTo(400);
        JsonNode fieldErrors = json(result.body()).get("fieldErrors");
        assertThat(fieldErrors.get("email").asString()).contains("valid email");
        assertThat(fieldErrors.get("password").asString()).contains("required");
    }

    @Test
    void login_createsSessionAndMeReturnsCurrentUser() throws Exception {
        HttpResult loginResult = call(null, "POST", "/api/auth/login",
                "{\"email\":\"" + customerA.getEmail().toUpperCase() + "\",\"password\":\"" + PASSWORD + "\"}");

        assertThat(loginResult.status()).isEqualTo(200);
        JsonNode loginBody = json(loginResult.body());
        assertThat(loginBody.get("id").asString()).isEqualTo(customerA.getId().toString());
        assertThat(loginBody.get("role").asString()).isEqualTo("CUSTOMER");
        assertThat(loginBody.has("passwordHash")).isFalse();

        Session session = login(customerA.getEmail());
        HttpResult me = call(session, "GET", "/api/auth/me", null);
        assertThat(me.status()).isEqualTo(200);
        assertThat(json(me.body()).get("email").asString()).isEqualTo(customerA.getEmail());
        assertThat(json(me.body()).get("fullName").asString()).isEqualTo("Customer A");
    }

    @Test
    void logout_invalidatesSession() throws Exception {
        Session session = login(customerA.getEmail());

        HttpResult logout = call(session, "POST", "/api/auth/logout", null);
        assertThat(logout.status()).isEqualTo(204);

        HttpResult meAfterLogout = call(session, "GET", "/api/auth/me", null);
        assertThat(meAfterLogout.status()).isEqualTo(401);
    }

    // ---------- tickets: identity comes from the session ----------

    @Test
    void customer_createsTicket_ownerIsSessionUserNotRequestBody() throws Exception {
        Session sessionA = login(customerA.getEmail());

        HttpResult result = call(sessionA, "POST", "/api/tickets",
                "{\"subject\":\"Cannot log in\",\"description\":\"Error on login page\","
                        + "\"customerId\":\"" + customerB.getId() + "\"}");

        assertThat(result.status()).isEqualTo(201);
        JsonNode body = json(result.body());
        assertThat(body.get("customerId").asString()).isEqualTo(customerA.getId().toString());
        assertThat(body.get("customerName").asString()).isEqualTo("Customer A");
        assertThat(body.get("status").asString()).isEqualTo("OPEN");
        createdTicketIds.add(UUID.fromString(body.get("id").asString()));
        // AI suggestions are disabled in tests: the ticket is created unclassified.
        Ticket created = ticketRepository.findById(createdTicketIds.getLast()).orElseThrow();
        assertThat(created.getCategory()).isNull();
        assertThat(created.getPriority()).isNull();
        assertThat(created.getSentiment()).isNull();
    }

    @Test
    void agent_cannotCreateTicket_returns403() throws Exception {
        Session session = login(agent.getEmail());

        HttpResult result = call(session, "POST", "/api/tickets", createTicketJson("Agent ticket"));

        assertThat(result.status()).isEqualTo(403);
        assertThat(json(result.body()).get("status").asInt()).isEqualTo(403);
    }

    // ---------- ownership (IDOR protection) ----------

    @Test
    void customerSeesOnlyOwnTickets_agentSeesWholeQueue() throws Exception {
        Session sessionA = login(customerA.getEmail());
        Session sessionB = login(customerB.getEmail());
        String ticketA = createTicket(sessionA, "Ticket A");
        String ticketB = createTicket(sessionB, "Ticket B");

        HttpResult listA = call(sessionA, "GET", "/api/tickets", null);
        assertThat(listA.status()).isEqualTo(200);
        List<String> idsA = new ArrayList<>();
        json(listA.body()).forEach(node -> idsA.add(node.get("id").asString()));
        assertThat(idsA).contains(ticketA).doesNotContain(ticketB);

        Session sessionAgent = login(agent.getEmail());
        HttpResult listAgent = call(sessionAgent, "GET", "/api/tickets", null);
        assertThat(listAgent.status()).isEqualTo(200);
        List<String> idsAgent = new ArrayList<>();
        json(listAgent.body()).forEach(node -> idsAgent.add(node.get("id").asString()));
        assertThat(idsAgent).contains(ticketA, ticketB);
    }

    @Test
    void customer_cannotViewAnotherCustomersTicket_returns403() throws Exception {
        Session sessionA = login(customerA.getEmail());
        Session sessionB = login(customerB.getEmail());
        String ticketA = createTicket(sessionA, "Private ticket");

        HttpResult result = call(sessionB, "GET", "/api/tickets/" + ticketA, null);

        assertThat(result.status()).isEqualTo(403);
        assertThat(json(result.body()).get("message").asString()).contains("own tickets");
    }

    @Test
    void customer_cannotChangeStatusOrReply_returns403() throws Exception {
        Session sessionA = login(customerA.getEmail());
        String ticketA = createTicket(sessionA, "Ticket A");

        HttpResult patch = call(sessionA, "PATCH", "/api/tickets/" + ticketA + "/status",
                "{\"status\":\"CLOSED\"}");
        assertThat(patch.status()).isEqualTo(403);

        HttpResult comment = call(sessionA, "POST", "/api/tickets/" + ticketA + "/comments",
                "{\"body\":\"Trying to reply\"}");
        assertThat(comment.status()).isEqualTo(403);
    }

    // ---------- agent reply + status workflow ----------

    @Test
    void agentReply_movesOpenTicketToInProgress_andIsVisibleToCustomer() throws Exception {
        Session sessionA = login(customerA.getEmail());
        String ticketA = createTicket(sessionA, "Ticket A");
        Session sessionAgent = login(agent.getEmail());

        HttpResult reply = call(sessionAgent, "POST", "/api/tickets/" + ticketA + "/comments",
                "{\"body\":\"  We are looking into this.  \"}");
        assertThat(reply.status()).isEqualTo(201);
        JsonNode replyBody = json(reply.body());
        assertThat(replyBody.get("body").asString()).isEqualTo("We are looking into this.");
        assertThat(replyBody.get("authorName").asString()).isEqualTo("Test Agent");

        HttpResult detail = call(sessionA, "GET", "/api/tickets/" + ticketA, null);
        assertThat(detail.status()).isEqualTo(200);
        JsonNode ticket = json(detail.body());
        assertThat(ticket.get("status").asString()).isEqualTo("IN_PROGRESS");
        assertThat(ticket.get("comments")).hasSize(1);
        assertThat(ticket.get("comments").get(0).get("body").asString())
                .isEqualTo("We are looking into this.");
    }

    @Test
    void agentReply_toUnknownTicket_returns404() throws Exception {
        Session sessionAgent = login(agent.getEmail());

        HttpResult result = call(sessionAgent, "POST", "/api/tickets/" + UUID.randomUUID() + "/comments",
                "{\"body\":\"Hello?\"}");

        assertThat(result.status()).isEqualTo(404);
    }

    @Test
    void agent_canResolveTicket_andClosedTicketRejectsFurtherChanges() throws Exception {
        Session sessionA = login(customerA.getEmail());
        String ticketA = createTicket(sessionA, "Ticket A");
        Session sessionAgent = login(agent.getEmail());

        HttpResult resolve = call(sessionAgent, "PATCH", "/api/tickets/" + ticketA + "/status",
                "{\"status\":\"RESOLVED\"}");
        assertThat(resolve.status()).isEqualTo(200);
        assertThat(json(resolve.body()).get("status").asString()).isEqualTo("RESOLVED");

        HttpResult close = call(sessionAgent, "PATCH", "/api/tickets/" + ticketA + "/status",
                "{\"status\":\"CLOSED\"}");
        assertThat(close.status()).isEqualTo(200);

        HttpResult reopen = call(sessionAgent, "PATCH", "/api/tickets/" + ticketA + "/status",
                "{\"status\":\"OPEN\"}");
        assertThat(reopen.status()).isEqualTo(409);
        assertThat(json(reopen.body()).get("status").asInt()).isEqualTo(409);
    }

    @Test
    void agent_canViewAnyTicket() throws Exception {
        Session sessionA = login(customerA.getEmail());
        String ticketA = createTicket(sessionA, "Ticket A");
        Session sessionAgent = login(agent.getEmail());

        HttpResult detail = call(sessionAgent, "GET", "/api/tickets/" + ticketA, null);

        assertThat(detail.status()).isEqualTo(200);
        assertThat(json(detail.body()).get("customerName").asString()).isEqualTo("Customer A");
    }
}
