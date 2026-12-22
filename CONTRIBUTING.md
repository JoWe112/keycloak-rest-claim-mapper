# Contributing

## Reporting bugs

Use the **Bug report** issue template. Include your Keycloak version, REST API type, query format, and relevant logs.

## Proposing features

Use the **Feature request** issue template. Describe the problem you're solving and the solution you have in mind.

## Development setup

**Requirements:** Java 21, Maven 3.9+, Keycloak 26.x

```bash
# Build
mvn clean package

# Build + run tests
mvn clean verify

# Skip tests
mvn clean package -DskipTests
```

Deploy the resulting JAR from `target/` to `/opt/keycloak/providers/` and restart Keycloak.

See [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md) for full deployment instructions.

## Workflow

1. **Open or find an issue** before writing code.
2. **Branch** from `main` using `<type>/<issue-number>-short-description`:
   - `fix/42-null-pointer-in-token-mapper`
   - `feat/17-oauth2-token-refresh`
3. **Commit** using [Conventional Commits](https://www.conventionalcommits.org/):
   - `fix(mapper): handle null attribute list`
   - `feat(admin): add test-query endpoint for transient users`
4. **Open a PR** — the PR template will guide you. Make sure `Closes #<issue>` is in the body.
5. **CI must pass** before merging. Request at least one review.

## Releasing

Releases follow [Semantic Versioning](https://semver.org/) and are published by the
[Release workflow](.github/workflows/release.yml) when a `v*.*.*` tag is pushed.

1. **Open a release issue** and a `chore/<issue>-release-X.Y.Z` PR that:
   - sets `<version>` in `pom.xml` to `X.Y.Z`;
   - turns the `## [Unreleased]` section of `CHANGELOG.md` into `## [X.Y.Z] - YYYY-MM-DD`;
   - updates `VERSION` / `MAPPER_VERSION` in `README.md` and `docs/DEPLOYMENT.md`.
2. **Merge** the PR, then tag the merge commit and push the tag:
   ```bash
   git checkout main && git pull
   git tag vX.Y.Z && git push origin vX.Y.Z
   ```
3. The workflow builds `kc-rest-claim-mapper-X.Y.Z.jar` and publishes the GitHub release.
   **The release notes are the `## [X.Y.Z]` section of `CHANGELOG.md`**, followed by a
   compare link to the previous tag. The workflow fails without publishing anything if
   that section is missing or empty, or if the tag does not match the `pom.xml` version.

To preview the notes locally:

```bash
.github/scripts/changelog-section.sh X.Y.Z
```

## Documentation

Update `docs/` alongside any logic or API changes. See [AGENTS.md](AGENTS.md) for the full documentation policy.
