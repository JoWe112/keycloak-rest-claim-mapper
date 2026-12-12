package com.github.jowe112.keycloak.mapper;

import org.junit.jupiter.api.Test;
import org.keycloak.models.ProtocolMapperModel;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for how {@link RestClaimMapper} handles mappers saved before the
 * token settings existed (#107).
 */
class RestClaimMapperTest {

    @Test
    void noTokenSettings_getsPreviousBehaviourInACopy() {
        ProtocolMapperModel saved = model(Map.of("endpoint.count", "2"));

        ProtocolMapperModel result = RestClaimMapper.withTokenSettings(saved);

        assertEquals(Map.of(
                "endpoint.count", "2",
                "id.token.claim", "true",
                "access.token.claim", "true",
                "lightweight.claim", "true",
                "userinfo.token.claim", "true",
                "introspection.token.claim", "false"), result.getConfig());
        assertEquals(Map.of("endpoint.count", "2"), saved.getConfig(), "the saved model must not be modified");
        // The cache keys for persistent users are built from the mapper ID.
        assertEquals("mapper-id", result.getId());
        assertEquals("mapper-name", result.getName());
        assertEquals("openid-connect", result.getProtocol());
        assertEquals(RestClaimMapper.PROVIDER_ID, result.getProtocolMapper());
    }

    @Test
    void anyTokenSettingPresent_leavesModelToKeycloaksRules() {
        for (String key : new String[] { "id.token.claim", "access.token.claim", "lightweight.claim",
                "userinfo.token.claim", "introspection.token.claim" }) {
            ProtocolMapperModel saved = model(Map.of(key, "false"));
            assertSame(saved, RestClaimMapper.withTokenSettings(saved), key);
        }
    }

    /** A mapper without any config must not make token issuance fail. */
    @Test
    void missingConfig_isHandled() {
        ProtocolMapperModel saved = model(Map.of());
        saved.setConfig(null);
        assertEquals("true", RestClaimMapper.withTokenSettings(saved).getConfig().get("id.token.claim"));
    }

    private static ProtocolMapperModel model(Map<String, String> config) {
        ProtocolMapperModel model = new ProtocolMapperModel();
        model.setId("mapper-id");
        model.setName("mapper-name");
        model.setProtocol("openid-connect");
        model.setProtocolMapper(RestClaimMapper.PROVIDER_ID);
        model.setConfig(new HashMap<>(config));
        return model;
    }
}
