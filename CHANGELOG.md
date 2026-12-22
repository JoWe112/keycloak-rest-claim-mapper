# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Changed
- The Release workflow uses the version's `CHANGELOG.md` section as the GitHub release notes instead of generated notes, and fails before publishing if that section is missing or the tag does not match the `pom.xml` version ([#119](https://github.com/JoWe112/keycloak-rest-claim-mapper/issues/119))

### Docs
- `CONTRIBUTING.md` describes the release process ([#119](https://github.com/JoWe112/keycloak-rest-claim-mapper/issues/119))
- The GraphQL (Apollo) example in the admin guide also passes `clientId`, and shows how to pass values as GraphQL variables ([#121](https://github.com/JoWe112/keycloak-rest-claim-mapper/issues/121))

## [1.4.0] - 2026-12-22

Adds a `clientId` variable for query scripts, and picks up upstream updates to
the libraries bundled inside the fat JAR. Existing mappers keep working as before.

### Added
- **`clientId` query variable** — the client ID of the client the token or SAML assertion is issued for can be selected as a query param and used in the query script. For persistent users, an endpoint that uses it is cached separately for each client, so a mapper in a shared client scope never puts one client's answer in another client's token ([#115](https://github.com/JoWe112/keycloak-rest-claim-mapper/issues/115))

### Changed
- A user attribute named `clientId` can no longer be used as a query param: the built-in `clientId` variable takes its place ([#115](https://github.com/JoWe112/keycloak-rest-claim-mapper/issues/115))
- Bundled **GraalVM** `25.4.4.1.1` → `25.6.5.1` ([#112](https://github.com/JoWe112/keycloak-rest-claim-mapper/pull/112))
- Bundled **Jackson** `2.22.4` → `2.23.1` ([#111](https://github.com/JoWe112/keycloak-rest-claim-mapper/pull/111))

### Tests
- Integration test with two clients sharing one client scope, checking each gets its own cached answer ([#115](https://github.com/JoWe112/keycloak-rest-claim-mapper/issues/115))

### Dependencies
- testcontainers-keycloak `4.4.0` → `4.4.1` ([#114](https://github.com/JoWe112/keycloak-rest-claim-mapper/pull/114))
- maven-failsafe-plugin `3.6.1` → `3.7.0` ([#113](https://github.com/JoWe112/keycloak-rest-claim-mapper/pull/113))

## [1.3.0] - 2026-12-12

Adds settings for choosing which tokens the claims are added to, and picks up
upstream updates to the libraries bundled inside the fat JAR. Existing mappers
keep working as before.

### Added
- **Token settings for the OIDC mapper** — choose whether the claims are added to the ID token, access token, lightweight access token, UserInfo and token introspection, as in Keycloak's built-in mappers. The REST APIs are not called for tokens that are turned off. Mappers saved before this release keep adding claims to the same tokens as before ([#107](https://github.com/JoWe112/keycloak-rest-claim-mapper/issues/107))

### Changed
- Bundled **GraalVM** `25.2.4` → `25.4.4.1.1` ([#95](https://github.com/JoWe112/keycloak-rest-claim-mapper/pull/95))
- Bundled **Apache HttpClient5** `5.6.4` → `5.6.5` ([#99](https://github.com/JoWe112/keycloak-rest-claim-mapper/pull/99))
- Bundled **Jackson** `2.22.1` → `2.22.4` ([#103](https://github.com/JoWe112/keycloak-rest-claim-mapper/pull/103))
- Bundled **json-smart** `2.6.0` → `2.6.1` ([#104](https://github.com/JoWe112/keycloak-rest-claim-mapper/pull/104))
- Bundled **slf4j-api** `2.0.18` → `2.0.20` ([#94](https://github.com/JoWe112/keycloak-rest-claim-mapper/pull/94))

### Fixed
- The fat JAR now bundles the `jackson-annotations` version that matches `jackson-databind` (`2.22`) instead of the older `2.21` brought in by Keycloak ([#105](https://github.com/JoWe112/keycloak-rest-claim-mapper/issues/105))

### Tests
- Integration tests for the token settings against a real Keycloak, including mappers saved before the settings existed ([#107](https://github.com/JoWe112/keycloak-rest-claim-mapper/issues/107))
- The Test Query integration test now runs against the Keycloak version the provider is compiled for, instead of a hardcoded `26.6.4` ([#105](https://github.com/JoWe112/keycloak-rest-claim-mapper/issues/105))

### Docs
- Deployment guide: the Dockerfile example uses Keycloak `26.8.1`, set once through a build argument ([#105](https://github.com/JoWe112/keycloak-rest-claim-mapper/issues/105))

### Dependencies
- Keycloak (compile target, `provided` scope) `26.7.1` → `26.8.1` ([#100](https://github.com/JoWe112/keycloak-rest-claim-mapper/pull/100))
- testcontainers-keycloak `4.3.1` → `4.4.0` ([#97](https://github.com/JoWe112/keycloak-rest-claim-mapper/pull/97))
- maven-compiler-plugin `3.15.0` → `3.16.0` ([#91](https://github.com/JoWe112/keycloak-rest-claim-mapper/pull/91))
- maven-surefire-plugin and maven-failsafe-plugin `3.5.6` → `3.6.1` ([#102](https://github.com/JoWe112/keycloak-rest-claim-mapper/pull/102), [#101](https://github.com/JoWe112/keycloak-rest-claim-mapper/pull/101))
- `actions/setup-java` `5` → `6` ([#86](https://github.com/JoWe112/keycloak-rest-claim-mapper/pull/86))

## [1.2.2] - 2026-08-19

Maintenance release. No changes to the mapper's own logic — this picks up
upstream updates to the libraries bundled inside the fat JAR.

### Changed
- Bundled **GraalVM** `25.1.3` → `25.2.4` ([#77](https://github.com/JoWe112/keycloak-rest-claim-mapper/pull/77))
- Bundled **Apache HttpClient5** → `5.6.4` ([#78](https://github.com/JoWe112/keycloak-rest-claim-mapper/pull/78), [#80](https://github.com/JoWe112/keycloak-rest-claim-mapper/pull/80))
- Bundled **Jackson** `2.22.0` → `2.22.1` ([#71](https://github.com/JoWe112/keycloak-rest-claim-mapper/pull/71))

### Tests
- Unit tests for the structured-claim cache codec, covering the collision-proof marker ([#68](https://github.com/JoWe112/keycloak-rest-claim-mapper/pull/68))
- Testcontainers integration test for the Test Query endpoint auth guard — asserts 401 / 403 / 200 / cross-realm rejection against a real Keycloak ([#70](https://github.com/JoWe112/keycloak-rest-claim-mapper/pull/70))

### Dependencies
- Keycloak (compile target, `provided` scope) `26.6.4` → `26.7.1`
- JUnit Jupiter → `6.1.3`; testcontainers-keycloak → `4.3.1`

## [1.2.1] - 2026-07-07

### Security
- **Fixed unauthenticated SSRF in the Test Query endpoint.** `POST /realms/{realm}/rest-claim-mapper/test-query` performed no authentication, so anyone who could reach it could make Keycloak issue live HTTP requests to arbitrary internal URLs and read the responses. It now requires a bearer token for a user holding the realm-management `manage-clients` role (401/403 otherwise) ([#57](https://github.com/JoWe112/keycloak-rest-claim-mapper/pull/57))

### Fixed
- Query scripts are now capped with a GraalVM statement limit (100k) so a runaway or infinite-loop script is cancelled promptly instead of tying up a worker thread until the fetch timeout ([#65](https://github.com/JoWe112/keycloak-rest-claim-mapper/pull/65))
- Structured-claim cache values use a collision-proof `U+E000` marker instead of a bare `json:` prefix, so a scalar value beginning with `json:` can no longer be mis-parsed as structured ([#64](https://github.com/JoWe112/keycloak-rest-claim-mapper/pull/64))

### Dependencies
- Keycloak `26.6.2` → `26.6.4`
- GraalVM `25.0.3` → `25.1.3`
- Jackson `2.19.2` → `2.22.0`
- Apache HttpClient5 → `5.6.2`
- JUnit Jupiter `6.1.0` → `6.1.1`
- maven-surefire-plugin `3.2.5` → `3.5.6`
- `actions/checkout` `6` → `7`

## [1.2.0] - 2026-04-30

### Added
- **Structured JSON claims** — prefix the claim name with `json:` (e.g. `$.data.User[0].team→json:teams`) to map an entire array of objects into a single OIDC/SAML claim, preserving the full JSON structure instead of flattening to `List<String>` ([#47](https://github.com/JoWe112/keycloak-rest-claim-mapper/pull/47))

### Fixed
- Normalized JSONPath output through Jackson to guarantee well-formed JSON in the token regardless of Jayway's internal provider types ([#47](https://github.com/JoWe112/keycloak-rest-claim-mapper/pull/47))
- Suppressed spurious GraalVM `truffleattach` warning at Keycloak startup when running from a fat JAR ([#47](https://github.com/JoWe112/keycloak-rest-claim-mapper/pull/47))
- Suppressed JBoss LogManager initialisation warning during `mvn clean package` ([#47](https://github.com/JoWe112/keycloak-rest-claim-mapper/pull/47))

### Docs
- Added tip explaining that appending `[0]` to a JSONPath expression forces a string claim value instead of an array ([#48](https://github.com/JoWe112/keycloak-rest-claim-mapper/pull/48))
- Expanded GraphQL section with structured JSON claim examples and notes on token size, SAML behaviour, and caching

### Dependencies
- Keycloak `26.5.5` → `26.6.2`
- GraalVM `25.0.2` → `25.0.3`
- Apache HttpClient5 `5.4.3` → `5.6.1`
- slf4j-api `2.0.17` → `2.0.18`
- JUnit Jupiter `5.11.4` → `5.12.2`
- `softprops/action-gh-release` `v1` → `v2`

## [1.1.0] - 2025-01-01

### Added
- Initial multi-endpoint REST claim mapper with parallel execution
- Support for persistent (imported) and transient (non-imported) users
- JSONPath and plain field mapping to OIDC and SAML claims
- GraalVM Polyglot JS query script evaluation
- TTL-based caching for persistent users
- Test Query admin panel
- API key, Basic Auth, and OAuth2 client credentials authentication

## [1.0.0] - 2024-11-01

### Added
- Initial release
