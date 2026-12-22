package com.github.jowe112.keycloak.mapper;

import org.jboss.logging.Logger;
import org.keycloak.models.*;
import org.keycloak.protocol.oidc.mappers.*;
import org.keycloak.provider.ProviderConfigProperty;
import org.keycloak.representations.AccessToken;
import org.keycloak.representations.IDToken;
import org.keycloak.representations.JsonWebToken;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Keycloak custom OIDC Protocol Mapper: <strong>REST Attribute
 * Enrichment</strong>.
 * <p>
 * At token issuance time this mapper:
 * <ol>
 * <li>Reads its configuration (up to {@value ConfigParser#MAX_ENDPOINTS} REST
 * endpoints).</li>
 * <li>Builds the user context (sub, username, email, …).</li>
 * <li>Detects whether the user is persistent (imported) or transient
 * (non-imported).</li>
 * <li>Delegates attribute enrichment to {@link PersistentUserHandler} or
 * {@link TransientUserHandler}.</li>
 * <li>Writes the returned claim values into the token.</li>
 * </ol>
 * <p>
 * Which tokens and responses get the claims is controlled by the same settings
 * as in Keycloak's built-in mappers. {@link AbstractOIDCProtocolMapper} checks
 * them and calls {@code setClaim} only where the claims are wanted, so no REST
 * call is made for a token type that is turned off.
 *
 * <h3>Registration</h3>
 * Registered via
 * {@code META-INF/services/org.keycloak.protocol.ProtocolMapper}.
 *
 * <h3>Deployment</h3>
 * Build a fat JAR and copy to {@code /opt/keycloak/providers/}.
 */
public class RestClaimMapper extends AbstractOIDCProtocolMapper
        implements OIDCAccessTokenMapper, OIDCIDTokenMapper, UserInfoTokenMapper, TokenIntrospectionTokenMapper {

    private static final Logger LOG = Logger.getLogger(RestClaimMapper.class);

    // ── Provider IDs ──────────────────────────────────────────────────────────

    public static final String PROVIDER_ID = "rest-claim-mapper";
    public static final String DISPLAY_TYPE = "REST Attribute Enrichment";
    public static final String DISPLAY_CATEGORY = TOKEN_MAPPER_CATEGORY;

    // ── Config property definitions ──────────────────────────────────────────

    /** Shared REST settings plus the OIDC-only token settings. */
    private static final List<ProviderConfigProperty> CONFIG_PROPERTIES;

    /**
     * Token settings that reproduce what this mapper did before it had any:
     * claims in the ID token, every access token and UserInfo, but not in the
     * introspection response.
     */
    private static final Map<String, String> LEGACY_TOKEN_SETTINGS = Map.of(
            OIDCAttributeMapperHelper.INCLUDE_IN_ID_TOKEN, "true",
            OIDCAttributeMapperHelper.INCLUDE_IN_ACCESS_TOKEN, "true",
            OIDCAttributeMapperHelper.INCLUDE_IN_LIGHTWEIGHT_ACCESS_TOKEN, "true",
            OIDCAttributeMapperHelper.INCLUDE_IN_USERINFO, "true",
            OIDCAttributeMapperHelper.INCLUDE_IN_INTROSPECTION, "false");

    static {
        List<ProviderConfigProperty> props = new ArrayList<>(RestMapperConfig.COMMON_PROPERTIES);
        OIDCAttributeMapperHelper.addIncludeInTokensConfig(props, RestClaimMapper.class);
        CONFIG_PROPERTIES = Collections.unmodifiableList(props);
    }

    // ── AbstractOIDCProtocolMapper overrides ──────────────────────────────────

    @Override
    public @NotNull String getId() {
        return PROVIDER_ID;
    }

    @Override
    public @NotNull String getDisplayType() {
        return DISPLAY_TYPE;
    }

    @Override
    public @NotNull String getDisplayCategory() {
        return DISPLAY_CATEGORY;
    }

    @Override
    public @NotNull String getHelpText() {
        return "Enriches tokens with attributes fetched from one or more external REST APIs. "
                + "Works for any federation (LDAP, AD, etc.) and supports both persistent "
                + "(imported) and transient (non-imported) users.";
    }

    @Override
    public @NotNull List<ProviderConfigProperty> getConfigProperties() {
        return CONFIG_PROPERTIES;
    }

    // ── Token transformation entry points ─────────────────────────────────────
    // The superclass checks the token settings. Keycloak passes the mapper as it
    // was saved, so the settings an older mapper lacks are filled in first.

    @Override
    public @NotNull AccessToken transformAccessToken(@NotNull AccessToken token,
            @NotNull ProtocolMapperModel mappingModel,
            @NotNull KeycloakSession session,
            @NotNull UserSessionModel userSession,
            @Nullable ClientSessionContext clientSessionCtx) {
        return super.transformAccessToken(token, withTokenSettings(mappingModel), session, userSession,
                clientSessionCtx);
    }

    @Override
    public @NotNull IDToken transformIDToken(@NotNull IDToken token,
            @NotNull ProtocolMapperModel mappingModel,
            @NotNull KeycloakSession session,
            @NotNull UserSessionModel userSession,
            @Nullable ClientSessionContext clientSessionCtx) {
        return super.transformIDToken(token, withTokenSettings(mappingModel), session, userSession,
                clientSessionCtx);
    }

    @Override
    public @NotNull AccessToken transformUserInfoToken(@NotNull AccessToken token,
            @NotNull ProtocolMapperModel mappingModel,
            @NotNull KeycloakSession session,
            @NotNull UserSessionModel userSession,
            @Nullable ClientSessionContext clientSessionCtx) {
        return super.transformUserInfoToken(token, withTokenSettings(mappingModel), session, userSession,
                clientSessionCtx);
    }

    @Override
    public @NotNull AccessToken transformIntrospectionToken(@NotNull AccessToken token,
            @NotNull ProtocolMapperModel mappingModel,
            @NotNull KeycloakSession session,
            @NotNull UserSessionModel userSession,
            @Nullable ClientSessionContext clientSessionCtx) {
        return super.transformIntrospectionToken(token, withTokenSettings(mappingModel), session, userSession,
                clientSessionCtx);
    }

    /**
     * Returns the mapper as the Admin Console should show it, so that an older
     * mapper displays, and on save keeps, the settings that actually apply.
     */
    @Override
    public @NotNull ProtocolMapperModel getEffectiveModel(@NotNull KeycloakSession session,
            @NotNull RealmModel realm,
            @NotNull ProtocolMapperModel mappingModel) {
        return super.getEffectiveModel(session, realm, withTokenSettings(mappingModel));
    }

    /**
     * Fills in {@link #LEGACY_TOKEN_SETTINGS} for a mapper that has none of the
     * token settings, i.e. one saved before they existed. Keycloak treats a
     * missing setting as off, so without this an upgrade would silently remove
     * the claims.
     * <p>
     * If at least one token setting is present the mapper is returned as is, and
     * Keycloak's usual rules apply to any that are missing.
     *
     * @return the given model, or a copy with the settings added; the given model
     *         is never modified
     */
    static @NotNull ProtocolMapperModel withTokenSettings(@NotNull ProtocolMapperModel model) {
        Map<String, String> config = model.getConfig() != null ? model.getConfig() : Map.of();
        if (LEGACY_TOKEN_SETTINGS.keySet().stream().anyMatch(config::containsKey)) {
            return model;
        }

        Map<String, String> completed = new HashMap<>(config);
        completed.putAll(LEGACY_TOKEN_SETTINGS);

        ProtocolMapperModel copy = new ProtocolMapperModel();
        copy.setId(model.getId());
        copy.setName(model.getName());
        copy.setProtocol(model.getProtocol());
        copy.setProtocolMapper(model.getProtocolMapper());
        copy.setConfig(completed);
        return copy;
    }

    // ── Core logic ────────────────────────────────────────────────────────────

    /**
     * Resolves REST claims and adds them to the token. Called by the superclass
     * for each token or response that the claims are turned on for; an
     * {@link AccessToken} is also an {@link IDToken}.
     */
    @Override
    protected void setClaim(@NotNull IDToken token,
            @NotNull ProtocolMapperModel mappingModel,
            @NotNull UserSessionModel userSession,
            @NotNull KeycloakSession session,
            @Nullable ClientSessionContext clientSessionCtx) {
        try {
            Map<String, String> config = mappingModel.getConfig();
            List<EndpointConfig> endpoints = ConfigParser.parse(config);

            if (endpoints.isEmpty()) {
                LOG.debugf("No endpoints configured for mapper '%s'", mappingModel.getName());
                return;
            }

            UserModel user = userSession.getUser();
            ClientModel client = clientOf(clientSessionCtx);
            Map<String, String> userCtx = RestMapperConfig.buildUserContext(user, userSession, client);

            long ttl = RestMapperConfig.parseLongOrDefault(config.get(RestMapperConfig.CFG_CACHE_TTL), 300L);

            Map<String, Object> claims;
            if (RestMapperConfig.isPersistentUser(user)) {
                claims = PersistentUserHandler.fetchAndCache(user, mappingModel.getId(),
                        client != null ? client.getId() : null, endpoints, userCtx, ttl);
            } else {
                claims = TransientUserHandler.fetchLive(endpoints, userCtx);
            }

            setClaims(token, claims);

        } catch (Exception e) {
            // Never block token issuance
            LOG.errorf(e, "RestClaimMapper: unexpected error — claims skipped for session %s",
                    userSession.getId());
        }
    }

    /**
     * Returns the client the token is issued for, or {@code null} if Keycloak
     * did not pass a client session.
     */
    private static @Nullable ClientModel clientOf(@Nullable ClientSessionContext clientSessionCtx) {
        if (clientSessionCtx == null || clientSessionCtx.getClientSession() == null) {
            return null;
        }
        return clientSessionCtx.getClientSession().getClient();
    }

    /**
     * Writes claim values into the token's other claims map.
     */
    private void setClaims(@NotNull JsonWebToken token, @NotNull Map<String, Object> claims) {
        for (Map.Entry<String, Object> entry : claims.entrySet()) {
            token.getOtherClaims().put(entry.getKey(), entry.getValue());
        }
    }

    // ── Utility helpers are now in RestMapperConfig ───────────────────────────
}
