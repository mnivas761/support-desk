package com.supportdesk;

import com.supportdesk.ai.AiReplyDraftService;
import com.supportdesk.ticket.ReplyDraft;
import com.supportdesk.ticket.ReplyDraftRepository;
import com.supportdesk.ticket.ReplyDraftStatus;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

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
    private ReplyDraftRepository replyDraftRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private AiReplyDraftService aiReplyDraftService;

    private final HttpClient http = HttpClient.newHttpClient();
    private final List<UUID> createdTicketIds = new ArrayList<>();
    private final List<UUID> createdUserIds = new ArrayList<>();
    private final List<UUID> createdDraftIds = new ArrayList<>();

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
        replyDraftRepository.deleteAllById(createdDraftIds);
        createdDraftIds.clear();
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

    // ---------- AI reply drafts (suggestion only; customer never sees them until approval) ----------

    @Test
    void customer_cannotAccessReplyDraftEndpoints_returns403() throws Exception {
        Session sessionA = login(customerA.getEmail());
        String ticketA = createTicket(sessionA, "Ticket A");

        HttpResult generate = call(sessionA, "POST", "/api/tickets/" + ticketA + "/reply-drafts", null);
        assertThat(generate.status()).isEqualTo(403);

        HttpResult list = call(sessionA, "GET", "/api/tickets/" + ticketA + "/reply-drafts", null);
        assertThat(list.status()).isEqualTo(403);

        HttpResult approve = call(sessionA, "POST",
                "/api/tickets/" + ticketA + "/reply-drafts/" + UUID.randomUUID() + "/approve",
                "{\"body\":\"Trying to approve\"}");
        assertThat(approve.status()).isEqualTo(403);
    }

    @Test
    void agent_generateReplyDraft_whenAiUnavailable_returns503() throws Exception {
        Session sessionA = login(customerA.getEmail());
        String ticketA = createTicket(sessionA, "Ticket A");
        Session sessionAgent = login(agent.getEmail());
        when(aiReplyDraftService.draft(any(), any(), anyList())).thenReturn(Optional.empty());

        HttpResult result = call(sessionAgent, "POST", "/api/tickets/" + ticketA + "/reply-drafts", null);

        assertThat(result.status()).isEqualTo(503);
        assertThat(json(result.body()).get("status").asInt()).isEqualTo(503);
        assertThat(json(result.body()).get("message").asString()).contains("write the reply manually");
    }

    @Test
    void agent_generatesAndApprovesDraft_replyVisibleOnlyAfterApproval() throws Exception {
        Session sessionA = login(customerA.getEmail());
        String ticketA = createTicket(sessionA, "Cannot log in");
        Session sessionAgent = login(agent.getEmail());
        when(aiReplyDraftService.draft(eq("Cannot log in"), eq("Something is not working."), anyList()))
                .thenReturn(Optional.of("AI draft: we are looking into it."));

        // Generate: stored as a PENDING draft, separate from ticket comments.
        HttpResult generated = call(sessionAgent, "POST", "/api/tickets/" + ticketA + "/reply-drafts", null);
        assertThat(generated.status()).isEqualTo(201);
        JsonNode generatedBody = json(generated.body());
        UUID draftId = UUID.fromString(generatedBody.get("id").asString());
        createdDraftIds.add(draftId);
        assertThat(generatedBody.get("ticketId").asString()).isEqualTo(ticketA);
        assertThat(generatedBody.get("body").asString()).isEqualTo("AI draft: we are looking into it.");
        assertThat(generatedBody.get("status").asString()).isEqualTo("PENDING");
        assertThat(replyDraftRepository.findById(draftId).orElseThrow().getStatus())
                .isEqualTo(ReplyDraftStatus.PENDING);

        // Before approval the customer sees no comment and no draft content.
        HttpResult before = call(sessionA, "GET", "/api/tickets/" + ticketA, null);
        assertThat(before.status()).isEqualTo(200);
        assertThat(json(before.body()).get("comments")).isEmpty();
        assertThat(before.body()).doesNotContain("AI draft");

        // The agent can list the pending draft.
        HttpResult pending = call(sessionAgent, "GET", "/api/tickets/" + ticketA + "/reply-drafts", null);
        assertThat(pending.status()).isEqualTo(200);
        assertThat(json(pending.body())).hasSize(1);
        JsonNode pendingDraft = json(pending.body()).get(0);
        assertThat(pendingDraft.get("id").asString()).isEqualTo(draftId.toString());
        assertThat(pendingDraft.get("body").asString()).isEqualTo("AI draft: we are looking into it.");
        assertThat(pendingDraft.get("status").asString()).isEqualTo("PENDING");

        // The agent edits the draft and approves it.
        HttpResult approve = call(sessionAgent, "POST",
                "/api/tickets/" + ticketA + "/reply-drafts/" + draftId + "/approve",
                "{\"body\":\"  Final edited reply.  \"}");
        assertThat(approve.status()).isEqualTo(201);
        assertThat(json(approve.body()).get("body").asString()).isEqualTo("Final edited reply.");
        assertThat(json(approve.body()).get("authorName").asString()).isEqualTo("Test Agent");

        // The approved text is now a visible reply and the ticket moved to IN_PROGRESS.
        HttpResult after = call(sessionA, "GET", "/api/tickets/" + ticketA, null);
        assertThat(after.status()).isEqualTo(200);
        assertThat(json(after.body()).get("status").asString()).isEqualTo("IN_PROGRESS");
        assertThat(json(after.body()).get("comments")).hasSize(1);
        assertThat(json(after.body()).get("comments").get(0).get("body").asString())
                .isEqualTo("Final edited reply.");
        assertThat(replyDraftRepository.findById(draftId).orElseThrow().getStatus())
                .isEqualTo(ReplyDraftStatus.APPROVED);

        // The approved draft is no longer pending and cannot be approved again.
        HttpResult pendingAfter = call(sessionAgent, "GET", "/api/tickets/" + ticketA + "/reply-drafts", null);
        assertThat(json(pendingAfter.body())).isEmpty();
        HttpResult secondApprove = call(sessionAgent, "POST",
                "/api/tickets/" + ticketA + "/reply-drafts/" + draftId + "/approve",
                "{\"body\":\"Second reply\"}");
        assertThat(secondApprove.status()).isEqualTo(409);
        assertThat(json(secondApprove.body()).get("message").asString()).contains("already been approved");
    }

    @Test
    void agent_approveDraft_forWrongTicketOrUnknownDraft_returns404() throws Exception {
        Session sessionA = login(customerA.getEmail());
        String ticketA = createTicket(sessionA, "Ticket A");
        String ticketB = createTicket(sessionA, "Ticket B");
        Session sessionAgent = login(agent.getEmail());

        Ticket ticket = ticketRepository.findById(UUID.fromString(ticketA)).orElseThrow();
        ReplyDraft draft = replyDraftRepository.save(new ReplyDraft(ticket, "AI draft"));
        UUID draftId = draft.getId();
        createdDraftIds.add(draftId);

        HttpResult wrongTicket = call(sessionAgent, "POST",
                "/api/tickets/" + ticketB + "/reply-drafts/" + draftId + "/approve",
                "{\"body\":\"Reply\"}");
        assertThat(wrongTicket.status()).isEqualTo(404);

        HttpResult unknownDraft = call(sessionAgent, "POST",
                "/api/tickets/" + ticketA + "/reply-drafts/" + UUID.randomUUID() + "/approve",
                "{\"body\":\"Reply\"}");
        assertThat(unknownDraft.status()).isEqualTo(404);

        assertThat(replyDraftRepository.findById(draftId).orElseThrow().getStatus())
                .isEqualTo(ReplyDraftStatus.PENDING);
    }

    @Test
    void agent_approveDraft_withBlankBody_returns400() throws Exception {
        Session sessionA = login(customerA.getEmail());
        String ticketA = createTicket(sessionA, "Ticket A");
        Session sessionAgent = login(agent.getEmail());

        Ticket ticket = ticketRepository.findById(UUID.fromString(ticketA)).orElseThrow();
        ReplyDraft draft = replyDraftRepository.save(new ReplyDraft(ticket, "AI draft"));
        UUID draftId = draft.getId();
        createdDraftIds.add(draftId);

        HttpResult result = call(sessionAgent, "POST",
                "/api/tickets/" + ticketA + "/reply-drafts/" + draftId + "/approve",
                "{\"body\":\"   \"}");

        assertThat(result.status()).isEqualTo(400);
        assertThat(json(result.body()).get("fieldErrors").get("body").asString()).contains("required");
        assertThat(replyDraftRepository.findById(draftId).orElseThrow().getStatus())
                .isEqualTo(ReplyDraftStatus.PENDING);
    }
}
