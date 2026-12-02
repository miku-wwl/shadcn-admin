package com.shadcn.admin;

import com.shadcn.admin.common.ApiProblem;
import com.shadcn.admin.security.Identity;
import com.shadcn.admin.users.Role;
import com.shadcn.admin.users.UserDirectory;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.servlet.session.cookie.secure=false", "admin.registration-enabled=true",
        "admin.bootstrap-email=postgres-integration@example.invalid", "springdoc.api-docs.enabled=true"
})
class AdminApiTest {
    private static final String ADMIN_EMAIL = "postgres-integration@example.invalid";
    private static final String ADMIN_PASSWORD = password();
    private static final String TOKEN_SECRET = UUID.randomUUID() + UUID.randomUUID().toString();

    @Container
    static final PostgreSQLContainer DATABASE = new PostgreSQLContainer("postgres:17.12-bookworm");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", DATABASE::getJdbcUrl);
        registry.add("spring.datasource.username", DATABASE::getUsername);
        registry.add("spring.datasource.password", DATABASE::getPassword);
        registry.add("admin.bootstrap-password", () -> ADMIN_PASSWORD);
        registry.add("admin.token-secret", () -> TOKEN_SECRET);
    }

    @LocalServerPort int port;
    @Autowired ObjectMapper json;
    @Autowired JdbcClient db;
    @Autowired UserDirectory directory;
    @Autowired TransactionTemplate transaction;
    @Autowired MockMvc mvc;
    @MockitoBean JavaMailSender mail;
    private final LinkedBlockingQueue<SimpleMailMessage> inbox = new LinkedBlockingQueue<>();

    @BeforeEach
    void prepare() {
        db.sql("DELETE FROM auth_rate_limits").update();
        doAnswer(call -> {
            inbox.add(call.getArgument(0));
            return null;
        }).when(mail).send(any(SimpleMailMessage.class));
    }

    @Test
    void sessionCsrfLoginAndLogoutUseTheDatabase() throws Exception {
        var client = new Client();
        client.get("/auth/me").expect(401);
        var before = client.get("/auth/csrf").expect(200);
        String token = before.json().path("token").asText();
        String cookie = client.cookie();
        assertThat(before.response.headers().firstValue("set-cookie").orElseThrow())
                .contains("HttpOnly", "SameSite=Lax", "Path=/");
        client.withoutCsrf("POST", "/auth/login", credentials(ADMIN_EMAIL, ADMIN_PASSWORD)).expect(403);
        client.login(ADMIN_EMAIL, password()).expect(401);
        var admin = client.login(ADMIN_EMAIL, ADMIN_PASSWORD).expect(200);
        assertThat(client.cookie()).isNotEqualTo(cookie);
        assertThat(admin.json().path("role").asText()).isEqualTo("superadmin");
        assertThat(client.get("/auth/me").expect(200).json()).isEqualTo(admin.json());
        assertThat(db.sql("SELECT count(*) FROM spring_session WHERE principal_name = :id")
                .param("id", id(admin)).query(Long.class).single()).isPositive();
        client.request("POST", "/auth/logout", "", "application/json", token).expect(403);
        String oldSession = client.cookie();
        client.post("/auth/logout", null).expect(204);
        client.get("/auth/me").expect(401);
        var response = HttpClient.newHttpClient().send(HttpRequest.newBuilder(url("/auth/me"))
                .header("Cookie", "ADMIN_SESSION=" + oldSession).GET().build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(401);
    }

    @Test
    void springSecurityChecksCsrfBeforeAuthenticatedMutations() throws Exception {
        mvc.perform(post("/api/v1/tasks").contentType("application/json").content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/tasks").with(csrf().asHeader()).contentType("application/json").content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void staleBrowserIdentityCannotReadOrWriteUnderTheCurrentCookie() throws Exception {
        var root = admin();
        var member = create(root, "cashier");
        String csrf = member.client.csrfToken();
        String rootId = id(root.get("/auth/me").expect(200));
        var body = json.writeValueAsString(Map.of("items", List.of("documents")));
        member.client.request("GET", "/auth/me", "", "application/json", null, rootId).expect(401);
        member.client.request("PUT", "/settings/display", body, "application/json", csrf, rootId).expect(401);
        assertThat(member.client.get("/settings/display").expect(200).json().path("items").get(0).asText())
                .isEqualTo("recents");
        member.client.request("PUT", "/settings/display", body, "application/json", csrf, member.id).expect(200);
        assertThat(member.client.get("/settings/display").expect(200).json().path("items").get(0).asText())
                .isEqualTo("documents");
    }

    @Test
    void credentialVersionIsRevalidatedInsideWriteTransactions() throws Exception {
        var root = admin();
        var manager = create(root, "manager");
        UUID id = UUID.fromString(manager.id);
        long version = db.sql("SELECT auth_version FROM users WHERE id = :id")
                .param("id", id).query(Long.class).single();
        var original = new Identity(id, version, Role.manager);
        transaction.executeWithoutResult(status -> assertThat(directory.lockCurrent(original).id()).isEqualTo(id));
        root.patch("/users/" + manager.id, Map.of("role", "cashier")).expect(200);
        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> directory.lockCurrent(original)))
                .isInstanceOfSatisfying(ApiProblem.class, problem -> assertThat(problem.status().value()).isEqualTo(401));
    }

    @Test
    void passwordRulesCountUnicodeCharactersAndBcryptBytesSeparately() throws Exception {
        var root = admin();
        String symbol = new String(Character.toChars(0x1f600));
        root.post("/users", userFields(email(), "short-unicode", symbol.repeat(6), "cashier")).expect(400);
        root.post("/users", userFields(email(), "long-unicode", symbol.repeat(19), "cashier")).expect(400);
        String address = email();
        String password = symbol.repeat(18);
        root.post("/users", userFields(address, "valid-unicode", password, "cashier")).expect(201);
        new Client().login(address, password).expect(200);
    }

    @Test
    void validationRejectsCharactersPostgresCannotStoreBeforeWriting() throws Exception {
        var root = admin();
        var fields = new java.util.HashMap<>(userFields(email(), "unicode-field", password(), "cashier"));
        fields.put("firstName", "Example" + (char) 0);
        assertThat(root.post("/users", fields).expect(400).json().path("errors").has("firstName")).isTrue();
        String username = root.get("/auth/me").expect(200).json().path("username").asText();
        assertThat(root.put("/settings/profile", Map.of("username", username, "bio", "Example" + (char) 0))
                .expect(400).json().path("errors").has("bio")).isTrue();
    }

    @Test
    void registrationCodeExpiresIsSingleUseAndPasswordResetRevokesSessions() throws Exception {
        var client = new Client();
        String email = email();
        String password = password();
        client.post("/auth/register", credentials(email, password)).expect(204);
        String originalCode = readMail(email, "\\b([0-9]{6})\\b");
        client.login(email, password).expect(401);
        db.sql("""
                UPDATE auth_challenges SET issued_at = now() - interval '20 minutes', expires_at = now() - interval '10 minutes'
                WHERE user_id IN (SELECT id FROM users WHERE email = :email)
                """).param("email", email).update();
        client.post("/auth/otp/verify", Map.of("email", email, "otp", originalCode)).expect(400);
        client.post("/auth/otp/resend", Map.of("email", email)).expect(204);
        String code = readMail(email, "\\b([0-9]{6})\\b");
        client.post("/auth/otp/verify", Map.of("email", email, "otp", code)).expect(204);
        client.post("/auth/otp/verify", Map.of("email", email, "otp", code)).expect(400);
        assertThat(client.login(email, password).expect(200).json().path("role").asText()).isEqualTo("cashier");

        var resetter = new Client();
        resetter.post("/auth/forgot-password", Map.of("email", email)).expect(204);
        String reset = readMail(email, "/reset-password#token=([A-Za-z0-9_-]{43})");
        String replacement = password();
        resetter.post("/auth/reset-password", Map.of("token", reset, "password", replacement)).expect(204);
        client.get("/auth/me").expect(401);
        resetter.post("/auth/reset-password", Map.of("token", reset, "password", password)).expect(400);
        client.login(email, password).expect(401);
        client.login(email, replacement).expect(200);
    }

    @Test
    void wrongVerificationAttemptsPersistAndResendIsThrottled() throws Exception {
        var client = new Client();
        String email = email();
        client.post("/auth/register", credentials(email, password())).expect(204);
        String code = readMail(email, "\\b([0-9]{6})\\b");
        client.post("/auth/otp/resend", Map.of("email", email)).expect(204);
        assertThat(inbox.poll(300, TimeUnit.MILLISECONDS)).isNull();
        String wrong = "000000".equals(code) ? "111111" : "000000";
        for (int count = 0; count < 5; count++) {
            client.post("/auth/otp/verify", Map.of("email", email, "otp", wrong)).expect(400);
        }
        client.post("/auth/otp/verify", Map.of("email", email, "otp", code)).expect(400);
        assertThat(db.sql("""
                SELECT attempts FROM auth_challenges c JOIN users u ON c.user_id = u.id WHERE u.email = :email
                """).param("email", email).query(Integer.class).single()).isEqualTo(5);
    }

    @Test
    void invitationsRequireEmailPossessionAndPreserveTheGrantedRole() throws Exception {
        var admin = admin();
        var visitor = new Client();
        String email = email();
        admin.post("/users/invitations", Map.of("email", email, "role", "manager", "message", "Welcome aboard."))
                .expect(201);
        String token = readMail(email, "/accept-invitation#token=([A-Za-z0-9_-]{43})");
        var fields = Map.of("token", token, "password", password());
        visitor.post("/auth/invitations/accept", fields).expect(204);
        visitor.post("/auth/invitations/accept", fields).expect(400);
        assertThat(visitor.login(email, fields.get("password")).expect(200).json().path("role").asText())
                .isEqualTo("manager");
        assertThat(visitor.get("/settings/profile").expect(200).json().path("verifiedEmails").get(0).asText())
                .isEqualTo(email);
    }

    @Test
    void roleBoundariesAndRequestScopeAreEnforced() throws Exception {
        var root = admin();
        String rootId = id(root.get("/auth/me").expect(200));
        var staff = create(root, "admin");
        var otherAdmin = create(root, "admin");
        var manager = create(root, "manager");
        var cashier = create(root, "cashier");
        staff.client.get("/audit-logs").expect(200);
        staff.client.get("/integrations").expect(200);
        staff.client.patch("/integrations/github", Map.of("enabled", true)).expect(200);
        assertThat(root.get("/integrations").expect(200).json().valueStream()
                .filter(item -> item.path("id").asText().equals("github")).findFirst().orElseThrow().path("enabled").asBoolean())
                .isFalse();
        staff.client.patch("/users/" + rootId, Map.of("status", "suspended")).expect(403);
        staff.client.patch("/users/" + otherAdmin.id, Map.of("status", "inactive")).expect(403);
        staff.client.patch("/users/" + cashier.id, Map.of("role", "admin")).expect(403);
        staff.client.post("/users/bulk-status", Map.of("ids", List.of(manager.id, rootId), "status", "inactive"))
                .expect(403);
        assertThat(root.get("/users/" + manager.id).expect(200).json().path("status").asText()).isEqualTo("active");
        root.patch("/users/" + rootId, Map.of("status", "inactive")).expect(409);
        root.delete("/users/" + rootId, Map.of("confirmation", "platform-admin")).expect(403);

        manager.client.get("/users").expect(200);
        manager.client.post("/users/bulk-delete", Map.of("ids", List.of(cashier.id), "confirmation", "DELETE")).expect(403);
        manager.client.post("/tasks", task("Manager-created task", "todo", "critical")).expect(201);
        manager.client.get("/integrations").expect(403);
        cashier.client.get("/users").expect(403);
        cashier.client.get("/tasks").expect(200);
        cashier.client.post("/tasks/bulk-update", Map.of("ids", List.of("TASK-1001"), "status", "done")).expect(403);
        cashier.client.get("/settings/account/" + manager.id).expect(404);
        cashier.client.get("/audit-logs").expect(403);
        cashier.client.get("/dashboard/overview").expect(200);
    }

    @Test
    void concurrentAdministratorDeactivationsPreserveAnActiveSuperadmin() throws Exception {
        var original = admin();
        String originalId = id(original.get("/auth/me").expect(200));
        var second = create(original, "superadmin");
        var ready = new CountDownLatch(1);
        var input = Map.of("status", "inactive");
        try (var workers = Executors.newFixedThreadPool(2)) {
            var deactivateSecond = workers.submit(() -> {
                ready.await();
                return original.patch("/users/" + second.id, input).response.statusCode();
            });
            var deactivateOriginal = workers.submit(() -> {
                ready.await();
                return second.client.patch("/users/" + originalId, input).response.statusCode();
            });
            ready.countDown();
            var results = List.of(deactivateSecond.get(20, TimeUnit.SECONDS), deactivateOriginal.get(20, TimeUnit.SECONDS));
            assertThat(results.stream().filter(status -> status == 200)).hasSize(1);
            assertThat(results).allMatch(status -> status == 200 || status == 401 || status == 403);
            assertThat(db.sql("SELECT count(*) FROM users WHERE role = 'superadmin' AND status = 'active'")
                    .query(Long.class).single()).isEqualTo(1);
        } finally {
            db.sql("UPDATE users SET status = 'active' WHERE id = :id")
                    .param("id", UUID.fromString(originalId)).update();
            var restored = admin();
            String username = restored.get("/users/" + second.id).expect(200).json().path("username").asText();
            restored.delete("/users/" + second.id, Map.of("confirmation", username)).expect(204);
        }
    }

    @Test
    void bulkInvitationsRotatePendingLinksAndCommitForEverySelectedUser() throws Exception {
        var root = admin();
        var firstEmail = email();
        var secondEmail = email();
        String pattern = "/accept-invitation#token=([A-Za-z0-9_-]{43})";
        String first = id(root.post("/users/invitations", Map.of("email", firstEmail, "role", "manager")).expect(201));
        String firstOld = readMail(firstEmail, pattern);
        String second = id(root.post("/users/invitations", Map.of("email", secondEmail, "role", "cashier")).expect(201));
        readMail(secondEmail, pattern);
        db.sql("UPDATE invitations SET issued_at = now() - interval '2 minutes' WHERE user_id IN (:ids)")
                .param("ids", List.of(UUID.fromString(first), UUID.fromString(second))).update();
        root.post("/users/bulk-invite", Map.of("ids", List.of(first, second), "message", "Welcome.")).expect(204);
        var recipients = new java.util.HashSet<String>();
        for (int index = 0; index < 2; index++) {
            var message = inbox.poll(8, TimeUnit.SECONDS);
            assertThat(message).isNotNull();
            assertThat(message.getText()).contains("Welcome.").doesNotContain(firstOld);
            recipients.addAll(List.of(message.getTo()));
        }
        assertThat(recipients).containsExactlyInAnyOrder(firstEmail, secondEmail);
        new Client().post("/auth/invitations/accept", Map.of("token", firstOld, "password", password())).expect(400);
        assertThat(root.get("/audit-logs").expect(200).body()).contains("user.bulk-invite");
    }

    @Test
    void usersValidateMaintainPasswordsAndRevokeChangedSessions() throws Exception {
        var root = admin();
        var user = create(root, "manager");
        var username = root.get("/users/" + user.id).expect(200).json().path("username").asText();
        root.post("/users", userFields(user.email.toUpperCase(java.util.Locale.ROOT), "unique-example", password(), "cashier"))
                .expect(409);
        root.post("/users", userFields(email(), username.toUpperCase(java.util.Locale.ROOT), password(), "cashier")).expect(409);
        root.patch("/users/" + user.id, Map.of("firstName", "Updated", "password", "")).expect(200);
        user.client.get("/auth/me").expect(200);
        user.client.login(user.email, user.password).expect(200);
        root.patch("/users/" + user.id, Map.of("role", "cashier")).expect(200);
        user.client.get("/auth/me").expect(401);
        user.client.login(user.email, user.password).expect(200);
        String newPassword = password();
        root.patch("/users/" + user.id, Map.of("password", newPassword)).expect(200);
        user.client.get("/auth/me").expect(401);
        user.client.login(user.email, newPassword).expect(200);
        root.post("/users/bulk-status", Map.of("ids", List.of(user.id, UUID.randomUUID()), "status", "suspended"))
                .expect(404);
        user.client.get("/auth/me").expect(200);
        root.post("/users/bulk-status", Map.of("ids", List.of(user.id), "status", "suspended")).expect(204);
        user.client.get("/auth/me").expect(401);
        user.client.login(user.email, newPassword).expect(401);
        root.delete("/users/" + user.id, Map.of("confirmation", "wrong")).expect(400);
        root.delete("/users/" + user.id, Map.of("confirmation", username)).expect(204);
        root.get("/users/" + user.id).expect(404);
        assertThat(db.sql("SELECT email FROM users WHERE id = :id").param("id", UUID.fromString(user.id))
                .query(String.class).single()).endsWith("@deleted.invalid");
        assertThat(root.get("/audit-logs").expect(200).body()).contains("user.delete", "user.role-change", "user.status-change");
    }

    @Test
    void taskCsvImportExportAndBulkOperationsAreAtomic() throws Exception {
        var admin = admin();
        var first = admin.post("/tasks", task("First task", "todo", "critical")).expect(201);
        var second = admin.post("/tasks", task("Second task", "backlog", "low")).expect(201);
        assertThat(id(first)).isNotEqualTo(id(second)).matches("TASK-[0-9]+");
        admin.patch("/tasks/" + id(first), Map.of("status", "unknown")).expect(400);
        admin.patch("/tasks/" + id(first), Map.of("title", "Updated task", "label", "bug")).expect(200);
        admin.post("/tasks/bulk-update", Map.of("ids", List.of(id(first), id(second)), "status", "done", "priority", "critical"))
                .expect(204);
        assertThat(admin.get("/tasks/" + id(second)).expect(200).body()).contains("\"status\":\"done\"", "\"priority\":\"critical\"");
        String header = "id,title,status,label,priority\r\n";
        long count = db.sql("SELECT count(*) FROM tasks").query(Long.class).single();
        admin.csv(header + ",Good,todo,feature,low\r\n,Bad,invalid,bug,high\r\n").expect(400);
        admin.csv(header + id(first) + ",Existing,todo,feature,low\r\n").expect(409);
        admin.csv(header + "TASK-9999,One,todo,feature,low\r\nTASK-9999,Two,todo,feature,low\r\n").expect(400);
        assertThat(db.sql("SELECT count(*) FROM tasks").query(Long.class).single()).isEqualTo(count);
        admin.csv("\ufeff" + header + ",\"Quoted, \"\"title\"\"\",in progress,documentation,critical\r\n"
                + ",=5+5,done,bug,low\r\n").expect(201);
        assertThat(admin.get("/tasks/export").expect(200).body()).contains("'=5+5", "Quoted, \"\"title\"\"");
        assertThat(admin.get("/tasks/export?ids=" + id(first)).expect(200).body())
                .contains("Updated task").doesNotContain("Second task");
        admin.post("/tasks/bulk-delete", Map.of("ids", List.of(id(first), "TASK-999999"))).expect(404);
        admin.get("/tasks/" + id(first)).expect(200);
        admin.post("/tasks/bulk-delete", Map.of("ids", List.of(id(first), id(second)))).expect(204);
        admin.get("/tasks/" + id(second)).expect(404);
        var third = admin.post("/tasks", task("Delete one", "todo", "low")).expect(201);
        admin.delete("/tasks/" + id(third), null).expect(204);
    }

    @Test
    void chatMembershipSenderAndPaginationAreEnforced() throws Exception {
        var owner = admin();
        var member = create(owner, "cashier");
        var other = create(owner, "manager");
        var outside = create(owner, "cashier");
        var people = Map.of("memberIds", List.of(member.id, other.id));
        String conversation = id(owner.post("/chats/conversations", people).expect(201));
        String path = "/chats/conversations/" + conversation + "/messages";
        outside.client.get(path).expect(404);
        outside.client.post(path, Map.of("content", "private")).expect(404);
        member.client.post(path, Map.of("content", "fake sender", "senderId", other.id)).expect(400);
        var first = member.client.post(path, Map.of("content", "First")).expect(201);
        var second = other.client.post(path, Map.of("content", "Second")).expect(201);
        assertThat(first.json().path("senderId").asText()).isEqualTo(member.id);
        assertThat(second.json().path("senderId").asText()).isEqualTo(other.id);
        var history = owner.get(path).expect(200).json().path("messages");
        assertThat(history.get(0).path("content").asText()).isEqualTo("First");
        assertThat(history.get(1).path("content").asText()).isEqualTo("Second");
        var page = member.client.get(path + "?limit=1").expect(200).json();
        assertThat(page.path("messages").get(0).path("content").asText()).isEqualTo("Second");
        assertThat(other.client.get(path + "?before=" + page.path("nextBefore").asText()).expect(200).body()).contains("First");
        var direct = Map.of("memberIds", List.of(member.id));
        assertThat(id(owner.post("/chats/conversations", direct).expect(201)))
                .isEqualTo(id(member.client.post("/chats/conversations",
                        Map.of("memberIds", List.of(id(owner.get("/auth/me").expect(200))))).expect(201)));
    }

    @Test
    void settingsAreTypedBoundToTheCurrentAccountAndPersist() throws Exception {
        var root = admin();
        var user = create(root, "cashier");
        String updated = "profile-" + UUID.randomUUID().toString().substring(0, 10);
        root.put("/settings/profile", Map.of("username", updated, "email", ADMIN_EMAIL, "bio", "An updated profile.",
                "urls", List.of(Map.of("value", "https://example.invalid/docs")))).expect(200);
        root.put("/settings/profile", Map.of("username", updated, "email", user.email)).expect(400);
        root.put("/settings/profile", Map.of("username", updated, "role", "cashier")).expect(400);
        root.put("/settings/account", Map.of("name", "New Name", "dob", "1992-03-07", "language", "ja")).expect(200);
        root.put("/settings/appearance", Map.of("font", "manrope", "theme", "dark")).expect(200);
        root.put("/settings/display", Map.of("items", List.of("desktop", "recents"))).expect(200);
        root.put("/settings/notifications", Map.of("type", "mentions", "mobile", true, "security_emails", false)).expect(400);
        root.put("/settings/notifications", Map.of("type", "mentions", "mobile", true, "security_emails", true)).expect(200);
        var restored = admin();
        assertThat(restored.get("/settings/profile").expect(200).body()).contains(updated, "An updated profile.", ADMIN_EMAIL);
        assertThat(restored.get("/settings/account").expect(200).body()).contains("New Name", "1992-03-07", "ja");
        assertThat(restored.get("/settings/appearance").expect(200).body()).contains("manrope", "dark");
        assertThat(restored.get("/settings/display").expect(200).body()).contains("desktop");
        assertThat(restored.get("/settings/notifications").expect(200).body()).contains("mentions", "\"mobile\":true");
        assertThat(user.client.get("/settings/profile").expect(200).body()).doesNotContain(updated, ADMIN_EMAIL);
        assertThat(user.client.get("/settings/appearance").expect(200).body()).doesNotContain("manrope", "dark");
    }

    @Test
    void dashboardQueriesAggregateRealValuesAndUseTruthfulEmptyStates() throws Exception {
        var root = admin();
        var empty = root.get("/dashboard/overview?from=2022-01-01&to=2022-04-01").expect(200).json();
        assertThat(empty.path("demo").asBoolean()).isFalse();
        assertThat(empty.path("revenue").asDouble()).isZero();
        assertThat(empty.path("recentSales").isEmpty()).isTrue();
        assertThat(root.get("/dashboard/analytics?from=2022-01-01&to=2022-04-01").expect(200).json()
                .path("bounceRate").isNull()).isTrue();
        db.sql("""
                INSERT INTO sales_transactions(id, customer_name, customer_email, amount, sold_at)
                VALUES (gen_random_uuid(), 'Example A', 'a@example.invalid', 35.10, '2022-03-03 00:00:00Z'),
                       (gen_random_uuid(), 'Example B', 'b@example.invalid', 12.40, '2022-01-01 00:00:00Z'),
                       (gen_random_uuid(), 'Later', 'c@example.invalid', 100, '2022-04-01 00:00:00Z')
                """).update();
        var overview = root.get("/dashboard/overview?from=2022-01-01&to=2022-04-01").expect(200).json();
        assertThat(overview.path("revenue").decimalValue()).isEqualByComparingTo("47.50");
        assertThat(overview.path("sales").asInt()).isEqualTo(2);
        assertThat(overview.path("monthlyRevenue").valueStream().map(row -> row.path("name").asText()).toList())
                .containsExactly("2022-01", "2022-02", "2022-03");
        assertThat(root.get("/dashboard/report?from=2022-01-01&to=2022-04-01").expect(200).body())
                .contains("production", "47.50");
        assertThat(db.sql("SELECT count(*) FROM flyway_schema_history WHERE success").query(Long.class).single())
                .isGreaterThanOrEqualTo(2);
    }

    private Client admin() throws Exception {
        var client = new Client();
        client.login(ADMIN_EMAIL, ADMIN_PASSWORD).expect(200);
        return client;
    }

    private Account create(Client admin, String role) throws Exception {
        String email = email();
        String password = password();
        String username = "person-" + UUID.randomUUID().toString().substring(0, 12);
        var response = admin.post("/users", userFields(email, username, password, role)).expect(201);
        var client = new Client();
        client.login(email, password).expect(200);
        return new Account(id(response), email, password, client);
    }

    private String readMail(String email, String regex) throws InterruptedException {
        var message = inbox.poll(8, TimeUnit.SECONDS);
        assertThat(message).isNotNull();
        assertThat(message.getTo()).containsExactly(email);
        var matcher = Pattern.compile(regex).matcher(message.getText());
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private URI url(String path) {
        return URI.create("http://127.0.0.1:" + port + "/api/v1" + path);
    }

    private static String id(Reply response) {
        return response.json().path("id").asText();
    }

    private static String email() {
        return UUID.randomUUID() + "@example.invalid";
    }

    private static String password() {
        return UUID.randomUUID().toString() + "q7!";
    }

    private static Map<String, String> credentials(String email, String password) {
        return Map.of("email", email, "password", password);
    }

    private static Map<String, String> userFields(String email, String username, String password, String role) {
        return Map.of("firstName", "Test", "lastName", "User", "email", email, "username", username,
                "phoneNumber", "+123456789", "password", password, "role", role);
    }

    private static Map<String, String> task(String title, String status, String priority) {
        return Map.of("title", title, "status", status, "label", "feature", "priority", priority);
    }

    private record Account(String id, String email, String password, Client client) {}

    private final class Client {
        private final CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        private final HttpClient http = HttpClient.newBuilder().cookieHandler(cookies).connectTimeout(Duration.ofSeconds(5)).build();

        String cookie() {
            return cookies.getCookieStore().getCookies().stream()
                    .filter(value -> value.getName().equals("ADMIN_SESSION")).findFirst().orElseThrow().getValue();
        }

        Reply login(String email, String password) throws Exception {
            return post("/auth/login", credentials(email, password));
        }

        Reply get(String path) throws Exception {
            return request("GET", path, "", "application/json", null);
        }

        Reply post(String path, Object body) throws Exception { return unsafe("POST", path, body); }
        Reply patch(String path, Object body) throws Exception { return unsafe("PATCH", path, body); }
        Reply put(String path, Object body) throws Exception { return unsafe("PUT", path, body); }
        Reply delete(String path, Object body) throws Exception { return unsafe("DELETE", path, body); }

        Reply unsafe(String method, String path, Object body) throws Exception {
            return request(method, path, body == null ? "" : json.writeValueAsString(body), "application/json", csrfToken());
        }

        Reply withoutCsrf(String method, String path, Object body) throws Exception {
            return request(method, path, json.writeValueAsString(body), "application/json", null);
        }

        Reply csv(String text) throws Exception {
            String boundary = "shadcn-" + UUID.randomUUID();
            String body = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"tasks.csv\"\r\n"
                    + "Content-Type: text/csv\r\n\r\n" + text + "\r\n--" + boundary + "--\r\n";
            return request("POST", "/tasks/import", body, "multipart/form-data; boundary=" + boundary, csrfToken());
        }

        String csrfToken() throws Exception {
            return get("/auth/csrf").expect(200).json().path("token").asText();
        }

        Reply request(String method, String path, String body, String contentType, String token) throws Exception {
            return request(method, path, body, contentType, token, null);
        }

        Reply request(String method, String path, String body, String contentType, String token, String expectedAccount)
                throws Exception {
            var request = HttpRequest.newBuilder(url(path)).timeout(Duration.ofSeconds(15))
                    .method(method, body.isEmpty() ? HttpRequest.BodyPublishers.noBody()
                            : HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
            if (!body.isEmpty()) request.header("Content-Type", contentType);
            if (token != null) request.header("X-CSRF-TOKEN", token);
            if (expectedAccount != null) request.header("X-Expected-Account", expectedAccount);
            return new Reply(http.send(request.build(), HttpResponse.BodyHandlers.ofString()));
        }
    }

    private final class Reply {
        private final HttpResponse<String> response;

        Reply(HttpResponse<String> response) {
            this.response = response;
        }

        Reply expect(int expected) {
            assertThat(response.statusCode()).as("%s %s returned %s", response.request().method(), response.uri(),
                    response.statusCode() >= 400 ? response.body() : "a success response").isEqualTo(expected);
            return this;
        }

        JsonNode json() { return json.readTree(body()); }
        String body() { return response.body(); }
    }
}
