package com.github.jowe112.keycloak.mapper;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import dasniko.testcontainers.keycloak.KeycloakContainer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.resource.RealmResource;
import org.keycloak.representations.idm.ClientRepresentation;
import org.keycloak.representations.idm.ClientScopeRepresentation;
import org.keycloak.representations.idm.ProtocolMapperRepresentation;
import org.testcontainers.Testcontainers;

import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static com.github.jowe112.keycloak.KeycloakTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration test for the {@code clientId} query variable (#115).
 * <p>
 * The REST mapper sits in one client scope shared by two clients, which is
 * where a cache keyed only by mapper would leak one client's answer into the
 * other client's token. Users created through the admin API are persistent, so
 * the cache is in play.
 */
class ClientIdQueryIT {

    private static final String CLAIM = "client_role";
    private static final String PASSWORD = "clientpw";
    private static final String SECRET = UUID.randomUUID().toString();

    private static final AtomicInteger restCalls = new AtomicInteger();
    private static HttpServer stub;
    private static KeycloakContainer keycloak;
    private static Keycloak admin;
    private static RealmResource realm;

    @BeforeAll
    static void startAll() throws Exception {
        // Stub REST API: answers {"role": "<value of the 'client' query param>"}.
        stub = HttpServer.create(new InetSocketAddress(0), 0);
        stub.createContext("/api", exchange -> {
            restCalls.incrementAndGet();
            String client = "";
            String query = exchange.getRequestURI().getRawQuery();
            if (query != null) {
                for (String pair : query.split("&")) {
                    if (pair.startsWith("client=")) {
                        client = URLDecoder.decode(pair.substring(7), StandardCharsets.UTF_8);
                    }
                }
            }
            byte[] body = JSON.writeValueAsBytes(Map.of("role", client));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        stub.start();
        Testcontainers.exposeHostPorts(stub.getAddress().getPort());

        keycloak = newKeycloak();
        keycloak.start();
        admin = keycloak.getKeycloakAdminClient();
        realm = admin.realm(REALM);
    }

    @AfterAll
    static void stopAll() {
        if (admin != null) {
            admin.close();
        }
        if (keycloak != null) {
            keycloak.stop();
        }
        if (stub != null) {
            stub.stop(0);
        }
    }

    // ── Tests ─────────────────────────────────────────────────────────────────

    /** Each client gets the answer for its own clientId, and each answer is cached. */
    @Test
    void sharedScope_eachClientGetsItsOwnCachedAnswer() throws Exception {
        String scopeId = createScope(Map.of(
                "endpoint.1.query.param.1", "clientId",
                "endpoint.1.query.script", "\"?client=\" + encodeURIComponent(clientId)"));
        String clientA = createClient(scopeId);
        String clientB = createClient(scopeId);
        String user = "clientuser-" + UUID.randomUUID();
        createUser(realm, user, PASSWORD);
        restCalls.set(0);

        assertEquals(clientA, claim(clientA, user));
        assertEquals(clientB, claim(clientB, user), "client B must not get client A's cached answer");
        assertEquals(2, restCalls.get());

        assertEquals(clientA, claim(clientA, user));
        assertEquals(clientB, claim(clientB, user));
        assertEquals(2, restCalls.get(), "repeat logins must be served from the per-client cache");
    }

    /** An endpoint that does not use clientId keeps one cache for all clients, as before. */
    @Test
    void sharedScope_withoutClientId_cacheIsSharedAcrossClients() throws Exception {
        String scopeId = createScope(Map.of(
                "endpoint.1.query.param.1", "username",
                "endpoint.1.query.script", "\"?client=fixed&user=\" + username"));
        String clientA = createClient(scopeId);
        String clientB = createClient(scopeId);
        String user = "shareduser-" + UUID.randomUUID();
        createUser(realm, user, PASSWORD);
        restCalls.set(0);

        assertEquals("fixed", claim(clientA, user));
        assertEquals("fixed", claim(clientB, user));
        assertEquals(1, restCalls.get(), "the second client must be served from the shared cache");
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /** Creates an OIDC client scope holding the REST mapper; returns its ID. */
    private static String createScope(Map<String, String> query) {
        Map<String, String> config = new java.util.HashMap<>(query);
        config.put("endpoint.count", "1");
        config.put("cache.ttl.seconds", "300");
        config.put("endpoint.1.url",
                "http://host.testcontainers.internal:" + stub.getAddress().getPort() + "/api");
        config.put("endpoint.1.mapping", "role->" + CLAIM);
        config.put("access.token.claim", "true");

        ProtocolMapperRepresentation mapper = new ProtocolMapperRepresentation();
        mapper.setName("rest");
        mapper.setProtocol("openid-connect");
        mapper.setProtocolMapper(RestClaimMapper.PROVIDER_ID);
        mapper.setConfig(config);

        ClientScopeRepresentation scope = new ClientScopeRepresentation();
        scope.setName("rest-scope-" + UUID.randomUUID());
        scope.setProtocol("openid-connect");
        scope.setProtocolMappers(List.of(mapper));

        try (var resp = realm.clientScopes().create(scope)) {
            assertEquals(201, resp.getStatus(), "failed to create client scope");
            String location = resp.getHeaderString("Location");
            return location.substring(location.lastIndexOf('/') + 1);
        }
    }

    /** Creates a confidential client with the scope as a default scope; returns its clientId. */
    private static String createClient(String scopeId) {
        String clientId = "client-" + UUID.randomUUID();
        ClientRepresentation client = new ClientRepresentation();
        client.setClientId(clientId);
        client.setSecret(SECRET);
        client.setPublicClient(false);
        client.setDirectAccessGrantsEnabled(true);

        try (var resp = realm.clients().create(client)) {
            assertEquals(201, resp.getStatus(), "failed to create client");
            String location = resp.getHeaderString("Location");
            realm.clients().get(location.substring(location.lastIndexOf('/') + 1)).addDefaultClientScope(scopeId);
        }
        return clientId;
    }

    /** Logs the user in to the client and returns the REST claim from the access token. */
    private static String claim(String clientId, String username) throws Exception {
        JsonNode tokens = postForm(keycloak.getAuthServerUrl() + "/realms/" + REALM
                + "/protocol/openid-connect/token", Map.of(
                        "grant_type", "password",
                        "client_id", clientId,
                        "client_secret", SECRET,
                        "username", username,
                        "password", PASSWORD,
                        "scope", "openid"));
        String jwt = tokens.path("access_token").asText();
        JsonNode payload = JSON.readTree(Base64.getUrlDecoder().decode(jwt.split("\\.")[1]));
        assertTrue(payload.has(CLAIM), "access token must carry " + CLAIM + ": " + payload);
        return payload.path(CLAIM).asText();
    }
}
