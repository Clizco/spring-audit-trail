# spring-audit-trail — Design

Date: 2026-12-01 · Author: Abraham Gonzalez (Clizco) · Status: approved

## Intent and why

Abraham's LinkedIn headline leads with Java / Spring Boot, but none of his public GitHub repos uses Spring Boot. Recruiters and technical reviewers who click through from LinkedIn find no proof. This repo is that proof.

It is the Spring Boot sibling of his published npm package **express-audit-trail** (github.com/Clizco/express-audit-trail, npm v0.1.0), which records who created, updated or deleted what, when and from where in Express apps. The story for interviews: "I built an audit-trail library for Express that runs in a production fleet platform, then built the Spring Boot version, which goes further: it records real field-level diffs from Hibernate."

Success = a technical reviewer opens the repo and, within a couple of minutes, sees idiomatic modern Spring (auto-configuration, Hibernate event listeners, Spring Security integration, solid tests, CI) and can run a demo with one command.

## Goals

- A Spring Boot **starter library**: add one dependency and JPA entities are audited with zero config.
- Each audit entry combines:
  - **What changed** — from Hibernate events: action (CREATE / UPDATE / DELETE), entity type, entity id, readable entity name, and for UPDATE a real diff `{ field: { old, new } }`; for CREATE the new state; for DELETE the last state.
  - **Who / from where** — from the current HTTP request and Spring Security: actor (id/username), HTTP method, path, IP, user agent. With no request (scheduled job, queue consumer, startup), actor = `SYSTEM` and HTTP fields are null.
  - Timestamp.
- Same principles as the npm package:
  - **Redacts secrets** (`password`, `token`, `secret`, `apiKey`… case-insensitive, partial match), extendable via config.
  - **Pluggable storage**: in-memory store and JDBC store (creates `audit_logs` table if missing), plus a simple `AuditStore` interface for custom stores.
  - **Never breaks the business transaction**: storage failures go to an error handler (default: log), never propagate.
  - **Never slows requests**: entries are written after the transaction commits, asynchronously.
- A runnable **example app** in the same repo (small REST API with a couple of entities, Spring Security basic auth, H2 or PostgreSQL via Docker Compose) plus an endpoint to browse audit logs.
- Tests (unit + Spring Boot integration tests) and GitHub Actions CI.
- An English README in the same style as express-audit-trail's (badges, one-line pitch, JSON example of an entry, options table, store docs), linking to the npm sibling. The npm README gets a line linking back (done manually by Abraham or in a follow-up).

## Non-goals

- No full entity versioning / history reconstruction (that is Hibernate Envers' job). This records an audit log, not restorable versions.
- No UI beyond the example's JSON endpoint.
- No non-JPA persistence (MongoDB, R2DBC) in v1.
- No auditing of read operations.
- Not published to Maven Central in v1 (see Distribution).

## Anti-goals (would be a failure even if it works)

- Looks like a tutorial CRUD. The library must be the star; the example app is secondary and small.
- Claims or numbers that are not true (downloads, production usage of *this* Java library). The README may say the npm sibling came from a production fleet platform, which is true; it must not say the Java version is used in production.
- Audit failures breaking or rolling back user transactions.
- Hard to run: a reviewer must be able to `./mvnw verify` and run the example without installing anything but a JDK (and optionally Docker).

## Constraints

- Java 21, Spring Boot 4.2.x (latest release on Maven Central as of 2026-12-01: 4.2.0), so Spring Framework 7, Hibernate 7, Jackson 3. Use the current Boot 4 auto-configuration conventions.
- Maven with the Maven Wrapper committed (`mvnw`); Abraham has JDK 21 locally but no Maven.
- Multi-module Maven build: library module(s) + example module.
- License MIT, © Abraham Gonzalez — same as the npm package.
- Spring Security is optional at runtime: when absent, the actor resolver falls back to `SYSTEM`/anonymous without errors.

## Approaches considered

- **A. HTTP-level (filter), same as the Express version.** Simple and mirrors npm exactly, but only sees the request body, not what actually changed, and misses non-HTTP changes.
- **B. JPA/Hibernate-level only.** Real diffs and non-HTTP changes, but no who/where context.
- **C. Combined (chosen by Abraham).** Hibernate event listeners produce the diff; request context + Spring Security enrich it with actor, method, path, IP and user agent; falls back to `SYSTEM` outside requests. Chosen because it is what a professional library would do and shows the deepest Spring knowledge, while staying a scoped project.

## Decided

- Approach C.
- Repo name `spring-audit-trail`, public, under github.com/Clizco.
- Audit all JPA entities by default (zero config, like the npm package's "audit every write"); opt out per entity with an annotation (e.g. `@AuditIgnore`) or per field (e.g. `@AuditIgnore` on a field, in addition to redaction), and via configuration (excluded entity types).
- Configuration under the `audit-trail.*` prefix, mirroring the npm option names where they make sense (`enabled`, `redact`, `name-keys`, `exclude`, store selection, async on/off).
- Entry fields mirror the npm JSON shape (`action`, `entityType`, `entityId`, `entityName`, `changes`, `actor`, `method`, `path`, `ip`, `userAgent`, `timestamp`), with `changes` holding the diff for UPDATE.
- Entity type default: entity class simple name in UPPER_SNAKE_CASE (`ExitOrder` → `EXIT_ORDER`), overridable by annotation.

## Settled after builder review (Claude's calls, marked as such)

- **Diff shape (Claude's call).** Basic columns: `{ field: { old, new } }`. `@ManyToOne` / `@OneToOne`: stored as the target's **id** only, read without initializing lazy proxies (never trigger lazy loading, never serialize entity graphs). Embeddables: flattened with dotted names (`address.city`). Collections (`@OneToMany`, `@ManyToMany`, element collections): **not diffed in v1**; documented as a known limitation.
- **One entry per entity per transaction (Claude's call).** A per-transaction collector keyed by entity type + id merges events: CREATE then UPDATE → one CREATE with the final state; UPDATE then DELETE → one DELETE; CREATE then DELETE → nothing. An UPDATE whose merged diff is empty (after redaction and ignored fields) is dropped. Multiple flushes merge into one UPDATE with the first `old` and last `new`.
- **Store contract (Claude's call).** `AuditStore` is write-only: `save(AuditEntry)` (and optionally `saveAll`). Querying is a separate optional interface `AuditQueryStore` with `find(AuditFilter, page, size)` filtering by entity type, entity id, actor id, action and time range. Both built-in stores implement it (mirrors the npm memory store's `find`). Custom stores only need `save`.
- **Delivery guarantee (Claude's call).** Async after commit is **best-effort**: on graceful shutdown the executor drains with a bounded wait (configurable, default 10s); entries can be lost on a crash. A bounded queue; when full, the entry is passed to the error handler (not silently dropped, never blocks the request). `audit-trail.async=false` writes synchronously after commit for users who prefer that. The README states this plainly.
- **Bypassing changes (Claude's call).** Bulk JPQL/native `UPDATE`/`DELETE`, `@Modifying` queries and `deleteAllInBatch` don't fire entity events and are **not audited**; documented as a limitation.

## Distribution (Claude's call, Abraham can override)

v1 is installable via **JitPack** from a GitHub release tag (no account setup needed). The POM is kept Maven-Central-ready (sources/javadoc jars, license, SCM, developer info) so publishing to Central later is configuration only; Central requires a Sonatype account and GPG key that only Abraham can create.

## Release scope (decided by Abraham, 2026-12-01)

The work goes all the way to publication: create the **public** repo `Clizco/spring-audit-trail` with `gh`, push, tag and create GitHub release **v0.1.0**, add `jitpack.yml` (JDK 21) and confirm the JitPack build succeeds for the multi-module project, so the README install snippet and badges point at a real tag. CI must be green before tagging.

## Left to the builder

- Exact module split and package names (suggest group `io.github.clizco`).
- Which Hibernate integration point (event listener registration via `Integrator` / `EntityManagerFactory` customizer, or interceptor) as long as it yields old/new state for updates and works with Boot 4 auto-configuration.
- How "after commit, async" is implemented (transaction synchronization + executor), and the default executor sizing.
- JDBC store table schema details (keep it close to the npm `audit_logs` columns; JSON stored as text/JSON column depending on dialect).
- Example app domain (suggestion: vehicles + workshop orders, echoing Abraham's fleet project) and whether the example uses H2 by default with an optional PostgreSQL profile.
- Test tooling (JUnit 5, AssertJ, Testcontainers for PostgreSQL in CI if practical).
