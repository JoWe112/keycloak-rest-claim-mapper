package com.github.jowe112.keycloak.mapper;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import dasniko.testcontainers.keycloak.KeycloakContainer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.resource.ProtocolMappersResource;
import org.keycloak.admin.client.resource.RealmResource;
import org.keycloak.representations.idm.ClientRepresentation;
import org.keycloak.representations.idm.ProtocolMapperRepresentation;
import org.keycloak.representations.idm.ProtocolMapperTypeRepresentation;
import org.testcontainers.Testcontainers;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.github.jowe112.keycloak.KeycloakTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration test for the "Add to ID token / access token / …" settings (#107).
 * <p>
 * Issues real tokens from a Keycloak running the built provider JAR and checks
 * where the REST claim ends up, including for mappers saved before the settings
 * existed.
 */
class TokenInclusionIT {

    private static final String CLAIM = "user_role";
    private static final String USER = "tokenuser";
    private static final String PASSWORD = "tokenpw";
    /** Client secret, generated for each test run. */
    private static final String SECRET = UUID.randomUUID().toString();

    /** The places a claim can be added to, with the config key that controls each. */
    enum Target {
        ID_TOKEN("id.token.claim"),
        ACCESS_TOKEN("access.token.claim"),
        LIGHTWEIGHT_ACCESS_TOKEN("lightweight.claim"),
        USERINFO("userinfo.token.claim"),
        INTROSPECTION("introspection.token.claim");

        final String key;

        Target(String key) {
            this.key = key;
        }
    }

    /** What the mapper did before the settings existed; must survive an upgrade. */
    private static final Set<Target> LEGACY_TARGETS = EnumSet.of(Target.ID_TOKEN, Target.ACCESS_TOKEN,
            Target.LIGHTWEIGHT_ACCESS_TOKEN, Target.USERINFO);

    private static final AtomicInteger restCalls = new AtomicInteger();
    private static HttpServer stub;
    private static KeycloakContainer keycloak;
    private static Keycloak admin;
    private static RealmResource realm;

    @BeforeAll
    static void startAll() throws Exception {
        // In-process stub for the external REST API; counts the calls it gets.
        stub = HttpServer.create(new InetSocketAddress(0), 0);
        stub.createContext("/api", exchange -> {
            restCalls.incrementAndGet();
            byte[] body = "{\"role\":\"admin\"}".getBytes(StandardCharsets.UTF_8);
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
        createUser(realm, USER, PASSWORD);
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

    @ParameterizedTest
    @EnumSource(Target.class)
    void onlyOneSettingOn_addsClaimOnlyThere(Target target) throws Exception {
        assertClaimAddedTo(EnumSet.of(target), settings(EnumSet.of(target)));
    }

    @ParameterizedTest
    @EnumSource(Target.class)
    void onlyOneSettingOff_addsClaimEverywhereElse(Target target) throws Exception {
        Set<Target> others = EnumSet.complementOf(EnumSet.of(target));
        assertClaimAddedTo(others, settings(others));
    }

    @Test
    void allSettingsOff_addsClaimNowhere() throws Exception {
        assertClaimAddedTo(EnumSet.noneOf(Target.class), settings(EnumSet.noneOf(Target.class)));
    }

    @Test
    void mapperSavedBeforeUpgrade_keepsAddingClaimToSameTokens() throws Exception {
        assertClaimAddedTo(LEGACY_TARGETS, Map.of());
    }

    /** The Admin Console loads the mapper and sends every setting back on save. */
    @Test
    void mapperSavedBeforeUpgrade_showsRealSettingsAndSurvivesResave() throws Exception {
        ProtocolMappersResource mappers = createClient(Map.of(), false);
        ProtocolMapperRepresentation shown = restMapper(mappers);

        for (Target target : Target.values()) {
            assertEquals(String.valueOf(LEGACY_TARGETS.contains(target)), shown.getConfig().get(target.key),
                    "Admin Console must show the setting that applies for " + target);
        }

        mappers.update(shown.getId(), shown);
        assertEquals(shown.getConfig(), restMapper(mappers).getConfig());
        assertClaimAddedTo(LEGACY_TARGETS, shown.getConfig());
    }

    @Test
    void settingsAreOfferedForOidcButNotSaml() {
        Map<String, List<ProtocolMapperTypeRepresentation>> types = admin.serverInfo().getInfo().getProtocolMapperTypes();

        assertEquals(Map.of(
                "id.token.claim", "true",
                "access.token.claim", "true",
                "lightweight.claim", "false",
                "userinfo.token.claim", "true",
                "introspection.token.claim", "true"),
                offeredSettings(types.get("openid-connect"), RestClaimMapper.PROVIDER_ID));
        assertEquals(Map.of(), offeredSettings(types.get("saml"), SamlRestClaimMapper.PROVIDER_ID));
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /** Explicit config for all five settings: on for the given targets, off for the rest. */
    private static Map<String, String> settings(Set<Target> on) {
        return Stream.of(Target.values())
                .collect(Collectors.toMap(t -> t.key, t -> String.valueOf(on.contains(t))));
    }

    /** Token settings (key → default) that a mapper type offers in the Admin Console. */
    private static Map<String, String> offeredSettings(List<ProtocolMapperTypeRepresentation> types, String providerId) {
        Set<String> keys = Stream.of(Target.values()).map(t -> t.key).collect(Collectors.toSet());
        return types.stream()
                .filter(type -> type.getId().equals(providerId))
                .findFirst().orElseThrow()
                .getProperties().stream()
                .filter(p -> keys.contains(p.getName()))
                .collect(Collectors.toMap(p -> p.getName(), p -> String.valueOf(p.getDefaultValue())));
    }

    /**
     * Checks that the claim is added to exactly the expected targets, and that
     * the REST API is called once per target and not for those turned off.
     */
    private static void assertClaimAddedTo(Set<Target> expected, Map<String, String> tokenSettings) throws Exception {
        EnumSet<Target> found = EnumSet.noneOf(Target.class);
        restCalls.set(0);

        // Client with regular access tokens
        String clientId = clientIdOf(createClient(tokenSettings, false));
        JsonNode tokens = requestTokens(clientId);
        String accessToken = tokens.path("access_token").asText();
        addIfClaimPresent(found, Target.ACCESS_TOKEN, decode(accessToken));
        addIfClaimPresent(found, Target.ID_TOKEN, decode(tokens.path("id_token").asText()));
        addIfClaimPresent(found, Target.USERINFO, userInfo(accessToken));
        JsonNode introspection = postForm(oidcUrl("token/introspect"), Map.of(
                "client_id", clientId, "client_secret", SECRET, "token", accessToken));
        assertTrue(introspection.path("active").asBoolean(), "introspection must succeed: " + introspection);
        addIfClaimPresent(found, Target.INTROSPECTION, introspection);

        long expectedCalls = expected.stream().filter(t -> t != Target.LIGHTWEIGHT_ACCESS_TOKEN).count();
        assertEquals(expectedCalls, restCalls.get(), "REST API must only be called where the claim is added");

        // Client with lightweight access tokens
        String lightweightClientId = clientIdOf(createClient(tokenSettings, true));
        addIfClaimPresent(found, Target.LIGHTWEIGHT_ACCESS_TOKEN,
                decode(requestTokens(lightweightClientId).path("access_token").asText()));

        assertEquals(expected, found);
    }

    private static void addIfClaimPresent(Set<Target> found, Target target, JsonNode claims) {
        if (claims.has(CLAIM)) {
            assertEquals("admin", claims.path(CLAIM).asText());
            found.add(target);
        }
    }

    /** Creates a client with the REST mapper and returns the client's mappers. */
    private static ProtocolMappersResource createClient(Map<String, String> tokenSettings, boolean lightweight) {
        String clientId = "client-" + UUID.randomUUID();

        Map<String, String> config = new HashMap<>(tokenSettings);
        config.put("endpoint.count", "1");
        config.put("cache.ttl.seconds", "0"); // no caching, so every lookup reaches the stub
        config.put("endpoint.1.url",
                "http://host.testcontainers.internal:" + stub.getAddress().getPort() + "/api");
        config.put("endpoint.1.mapping", "role->" + CLAIM);

        ClientRepresentation client = new ClientRepresentation();
        client.setClientId(clientId);
        client.setSecret(SECRET);
        client.setPublicClient(false);
        client.setDirectAccessGrantsEnabled(true);
        client.setAttributes(Map.of("client.use.lightweight.access.token.enabled", String.valueOf(lightweight)));
        client.setProtocolMappers(List.of(
                mapper("rest", RestClaimMapper.PROVIDER_ID, config),
                // Keycloak only lets a client introspect tokens it is an audience of
                mapper("audience", "oidc-audience-mapper", Map.of(
                        "included.client.audience", clientId,
                        "access.token.claim", "true",
                        "lightweight.claim", "true"))));

        try (var resp = realm.clients().create(client)) {
            assertEquals(201, resp.getStatus(), "failed to create client");
            String location = resp.getHeaderString("Location");
            String id = location.substring(location.lastIndexOf('/') + 1);
            return realm.clients().get(id).getProtocolMappers();
        }
    }

    private static ProtocolMapperRepresentation mapper(String name, String providerId, Map<String, String> config) {
        ProtocolMapperRepresentation rep = new ProtocolMapperRepresentation();
        rep.setName(name);
        rep.setProtocol("openid-connect");
        rep.setProtocolMapper(providerId);
        rep.setConfig(config);
        return rep;
    }

    private static ProtocolMapperRepresentation restMapper(ProtocolMappersResource mappers) {
        return mapperOfType(mappers, RestClaimMapper.PROVIDER_ID);
    }

    /** The audience mapper's config holds the client ID of the client it belongs to. */
    private static String clientIdOf(ProtocolMappersResource mappers) {
        return mapperOfType(mappers, "oidc-audience-mapper").getConfig().get("included.client.audience");
    }

    private static ProtocolMapperRepresentation mapperOfType(ProtocolMappersResource mappers, String providerId) {
        return mappers.getMappers().stream()
                .filter(m -> providerId.equals(m.getProtocolMapper()))
                .findFirst().orElseThrow();
    }

    private static JsonNode requestTokens(String clientId) throws Exception {
        return postForm(oidcUrl("token"), Map.of(
                "grant_type", "password",
                "client_id", clientId,
                "client_secret", SECRET,
                "username", USER,
                "password", PASSWORD,
                "scope", "openid"));
    }

    private static JsonNode userInfo(String accessToken) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(oidcUrl("userinfo")))
                .header("Authorization", "Bearer " + accessToken)
                .build();
        HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, resp.statusCode(), "userinfo failed: " + resp.body());
        return JSON.readTree(resp.body());
    }

    private static String oidcUrl(String endpoint) {
        return keycloak.getAuthServerUrl() + "/realms/" + REALM + "/protocol/openid-connect/" + endpoint;
    }

    /** Decodes a JWT's payload without verifying it. */
    private static JsonNode decode(String jwt) throws Exception {
        return JSON.readTree(Base64.getUrlDecoder().decode(jwt.split("\\.")[1]));
    }
}
