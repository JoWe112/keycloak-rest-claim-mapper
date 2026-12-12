package com.github.jowe112.keycloak;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dasniko.testcontainers.keycloak.KeycloakContainer;
import org.keycloak.admin.client.resource.RealmResource;
import org.keycloak.representations.idm.CredentialRepresentation;
import org.keycloak.representations.idm.UserRepresentation;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Helpers shared by the integration tests ({@code *IT}) that run the built
 * provider JAR in a real Keycloak.
 */
public final class KeycloakTestSupport {

    public static final ObjectMapper JSON = new ObjectMapper();
    public static final HttpClient HTTP = HttpClient.newHttpClient();

    /** Realm imported from {@code itest-realm.json}. */
    public static final String REALM = "itest";

    private KeycloakTestSupport() {
        // Utility class
    }

    /**
     * Creates a (not yet started) Keycloak container with the provider JAR and
     * the test realm. The image version is {@code keycloak.version} from
     * pom.xml, passed in by the failsafe plugin.
     */
    public static KeycloakContainer newKeycloak() throws IOException {
        String version = Objects.requireNonNull(System.getProperty("keycloak.version"),
                "System property keycloak.version is not set; run with 'mvn verify' "
                        + "or pass -Dkeycloak.version=<version>");
        return new KeycloakContainer("quay.io/keycloak/keycloak:" + version)
                .withProviderLibsFrom(List.of(findProviderJar()))
                .withRealmImportFile("/itest-realm.json");
    }

    /**
     * Creates a user through the admin API and returns its ID. The password is
     * non-temporary and no required actions are pending; realm-import users hit
     * "Account is not fully set up" on a direct-access grant otherwise.
     */
    public static String createUser(RealmResource realm, String username, String password) {
        CredentialRepresentation cred = new CredentialRepresentation();
        cred.setType(CredentialRepresentation.PASSWORD);
        cred.setValue(password);
        cred.setTemporary(false);

        UserRepresentation user = new UserRepresentation();
        user.setUsername(username);
        user.setEnabled(true);
        user.setEmailVerified(true);
        // KC 26's declarative user profile requires a complete profile; an
        // incomplete one adds a VERIFY_PROFILE action → "Account is not fully set up".
        user.setEmail(username + "@example.com");
        user.setFirstName(username);
        user.setLastName("Test");
        user.setRequiredActions(List.of());
        user.setCredentials(List.of(cred));

        try (var resp = realm.users().create(user)) {
            assertEquals(201, resp.getStatus(), "failed to create user " + username);
            String location = resp.getHeaderString("Location");
            return location.substring(location.lastIndexOf('/') + 1);
        }
    }

    /** Posts a form to a URL, expects HTTP 200 and returns the JSON response. */
    public static JsonNode postForm(String url, Map<String, String> form) throws Exception {
        String body = form.entrySet().stream()
                .map(e -> enc(e.getKey()) + "=" + enc(e.getValue()))
                .collect(Collectors.joining("&"));
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, resp.statusCode(), "request to " + url + " failed: " + resp.body());
        return JSON.readTree(resp.body());
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    /** Locates the shaded provider JAR built during the package phase. */
    private static File findProviderJar() throws IOException {
        File[] jars = new File("target").listFiles((dir, name) ->
                name.startsWith("kc-rest-claim-mapper-")
                        && name.endsWith(".jar")
                        && !name.startsWith("original-"));
        if (jars == null || jars.length == 0) {
            throw new IOException("Provider JAR not found in target/ — run 'mvn package' first");
        }
        return jars[0];
    }
}
