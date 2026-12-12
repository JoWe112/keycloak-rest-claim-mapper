package com.github.jowe112.keycloak.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import dasniko.testcontainers.keycloak.KeycloakContainer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.resource.RealmResource;
import org.keycloak.representations.idm.ClientRepresentation;
import org.keycloak.representations.idm.RoleRepresentation;
import org.testcontainers.Testcontainers;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static com.github.jowe112.keycloak.KeycloakTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration test for the SSRF auth guard on the Test Query endpoint
 * ({@code POST /realms/{realm}/rest-claim-mapper/test-query}), added in #57.
 * <p>
 * Spins up a real Keycloak with the built provider JAR and asserts that the
 * endpoint is reachable only by a realm admin. A tiny in-process HTTP stub
 * stands in for the external REST API the mapper would call.
 */
class QueryEndpointAuthIT {

    private static HttpServer stub;
    private static int stubPort;
    private static KeycloakContainer keycloak;

    @BeforeAll
    static void startAll() throws Exception {
        // In-process stub for the "external REST API" the mapper calls.
        stub = HttpServer.create(new InetSocketAddress(0), 0);
        stubPort = stub.getAddress().getPort();
        stub.createContext("/api", exchange -> {
            byte[] body = "{\"role\":\"admin\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        stub.start();
        // Make the host stub reachable from inside the container.
        Testcontainers.exposeHostPorts(stubPort);

        keycloak = newKeycloak();
        keycloak.start();

        createTestUsers();
    }

    /** Creates the two test users; only {@code adminuser} may manage clients. */
    private static void createTestUsers() {
        try (Keycloak admin = keycloak.getKeycloakAdminClient()) {
            RealmResource realm = admin.realm(REALM);

            createUser(realm, "plainuser", "plainpw");
            String adminUserId = createUser(realm, "adminuser", "adminpw");

            // Grant the realm-management manage-clients role to adminuser.
            ClientRepresentation realmMgmt = realm.clients()
                    .findByClientId("realm-management").get(0);
            RoleRepresentation manageClients = realm.clients().get(realmMgmt.getId())
                    .roles().get("manage-clients").toRepresentation();
            realm.users().get(adminUserId).roles()
                    .clientLevel(realmMgmt.getId()).add(List.of(manageClients));
        }
    }

    @AfterAll
    static void stopAll() {
        if (keycloak != null) {
            keycloak.stop();
        }
        if (stub != null) {
            stub.stop(0);
        }
    }

    // ── Tests ─────────────────────────────────────────────────────────────────

    @Test
    void noToken_returns401() throws Exception {
        HttpResponse<String> resp = postTestQuery(null);
        assertEquals(401, resp.statusCode(), "unauthenticated request must be rejected");
    }

    @Test
    void nonAdminToken_returns403() throws Exception {
        String token = passwordGrant(REALM, "test-cli", "plainuser", "plainpw");
        HttpResponse<String> resp = postTestQuery(token);
        assertEquals(403, resp.statusCode(), "authenticated non-admin must be forbidden");
    }

    @Test
    void realmAdminToken_returns200AndMapsClaims() throws Exception {
        String token = passwordGrant(REALM, "test-cli", "adminuser", "adminpw");
        HttpResponse<String> resp = postTestQuery(token);
        assertEquals(200, resp.statusCode(), "realm admin must be allowed");

        JsonNode body = JSON.readTree(resp.body());
        assertEquals("admin", body.path("mappedClaims").path("user_role").asText(),
                "mapper should map the stub's role field into user_role");
    }

    @Test
    void tokenFromDifferentRealm_returns401() throws Exception {
        // A token issued by the master realm must not be accepted for the itest realm.
        String masterToken = passwordGrant("master", "admin-cli",
                keycloak.getAdminUsername(), keycloak.getAdminPassword());
        HttpResponse<String> resp = postTestQuery(masterToken);
        assertEquals(401, resp.statusCode(), "a token from another realm must be rejected");
    }

    // ── Helpers ─────────────────────────────────────────────────────────────

    private static HttpResponse<String> postTestQuery(String bearerToken) throws Exception {
        String url = keycloak.getAuthServerUrl() + "/realms/" + REALM + "/rest-claim-mapper/test-query";
        String requestBody = """
                {
                  "url": "http://host.testcontainers.internal:%d/api",
                  "authType": "apikey",
                  "authValue": "",
                  "queryScript": "\\"\\"",
                  "mapping": "role->user_role",
                  "testVars": {}
                }
                """.formatted(stubPort);

        HttpRequest.Builder req = HttpRequest.newBuilder(URI.create(url))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody));
        if (bearerToken != null) {
            req.header("Authorization", "Bearer " + bearerToken);
        }
        return HTTP.send(req.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String passwordGrant(String realm, String clientId, String username, String password)
            throws Exception {
        return postForm(keycloak.getAuthServerUrl() + "/realms/" + realm + "/protocol/openid-connect/token", Map.of(
                "grant_type", "password",
                "client_id", clientId,
                "username", username,
                "password", password)).path("access_token").asText();
    }
}
