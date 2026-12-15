# Backend CI DB Connection Pool Setting

## Recommendation

Keep the connection-pool adjustment scoped to the backend CI job in `.github/workflows/foundation-ci.yml`:

```yaml
SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE: "5"
SPRING_DATASOURCE_HIKARI_MINIMUM_IDLE: "1"
```

This does not change the application's production datasource settings. It limits each Spring test context's Hikari pool to five connections and asks it to keep one idle connection.

## Reason

The backend job runs the full Gradle build, including the integration tests. Several `@SpringBootTest` configurations create separate Spring contexts, and each context owns a datasource pool. The CI MySQL service's default `max_connections` is 151. During a local reproduction of the merged CI source, accumulated test-context pools reached MySQL's connection limit and produced `Too many connections`; the recommendation integration test passed when run alone.

The CI log showed 18 Hikari pools. At the configured maximum, those pools can use up to 90 connections in total, leaving headroom below MySQL's 151-connection limit. The lower idle target also reduces connections retained by cached test contexts.

## Trade-off

A smaller pool may make tests that need many simultaneous database connections wait longer. The project’s concurrent integration tests and full backend build should continue to run under this setting. Do not raise each Hikari pool's maximum to address this issue: that increases the aggregate connections requested from MySQL.

## Verification

- The merged CI source passed `./gradlew clean build --no-daemon`: 510 tests passed, with schema integration tests included.
- Local full-build time was 6 minutes 17 seconds. There is no successful pre-change full-build measurement, so this alone does not establish a slowdown.
- The subsequent GitHub Actions Foundation CI run for commit `66f163d` completed successfully.

## Alternatives

If the CI connection limit is revisited, compare this setting with raising MySQL `max_connections` or reducing Spring's test-context cache size. Raising the server limit increases available database sessions and resource use; shrinking the context cache closes pools sooner but can recreate application contexts and lengthen the build. Keep either alternative scoped to CI and validate it with the full backend build.
