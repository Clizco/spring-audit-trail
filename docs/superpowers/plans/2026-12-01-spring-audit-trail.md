# spring-audit-trail Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A Spring Boot 4 starter that audits JPA entity changes (real Hibernate diffs) enriched with HTTP/Spring Security context, plus an example app, CI, and a public v0.1.0 release installable from JitPack.

**Architecture:** Library module `spring-audit-trail` (plain classes + Boot auto-configuration) and `example` module. Hibernate post-insert/update/delete listeners turn events into `PendingChange`s, captured with the request context on the request thread, merged per transaction, and handed to an `AuditWriter` after commit (async by default) that calls the configured `AuditStore`.

**Tech Stack:** Java 21, Spring Boot 4.2.0 (Spring Framework 7, Hibernate 7, Jackson 3 `tools.jackson.*`), Maven Wrapper, JUnit 5, AssertJ, H2, Testcontainers (PostgreSQL), GitHub Actions, JitPack.

**Spec:** `docs/superpowers/specs/2026-12-01-spring-audit-trail-design.md`

## Global Constraints

- Java 21; Spring Boot **4.2.0** imported as BOM (`spring-boot-dependencies`) in the root POM, not as parent of the library.
- Maven multi-module with committed Maven Wrapper (`mvnw`, `mvnw.cmd`, `.mvn/wrapper`). No global Maven install assumed.
- groupId `io.github.clizco`, root artifact `spring-audit-trail-parent`, library artifact `spring-audit-trail`, version `0.1.0`. Base package `io.github.clizco.audittrail`.
- MIT license, `© 2026 Abraham Gonzalez`.
- Spring Security and spring-webmvc are **optional** dependencies of the library; it must work when they are absent.
- Default redact list (verbatim from npm): `password, passwd, token, accessToken, refreshToken, secret, authorization, apiKey`; matching is case-insensitive substring (`user_password` is redacted).
- Default name keys (verbatim from npm): `name, title, email, username, slug`.
- Entry JSON fields: `action, entityType, entityId, entityName, changes, actor, method, path, ip, userAgent, timestamp`.
- Actor outside an HTTP request or without authentication: `id = "SYSTEM"`, `name = null`.
- Audit failures never propagate into the business transaction.
- README must not claim the Java library is used in production or quote download numbers.
- The `example` module is never published (`maven.deploy.skip=true`, `maven.install.skip` not set so JitPack still builds).

## Review Focus

1. **Entity with a lazy `@ManyToOne` that was never loaded** → changes record the target id, no extra SELECT is issued and no `LazyInitializationException` occurs (test in Task 7).
2. **Store throws on save** → business transaction still commits and the error handler receives the entries (Task 6 + Task 7).
3. **Save outside a Spring transaction** (e.g. `EntityManager` in a plain flush, or `@Transactional` missing) → entry still written, actor `SYSTEM` if no request (Task 7).
4. **Entity whose id is assigned by the database (IDENTITY)** → CREATE entry carries the generated id, not null (Task 7).
5. **Field named like a secret on an entity** (`apiKey`, `passwordHash`) → never appears in `changes`, even in UPDATE diffs (Task 2 + Task 7).

---

### Task 1: Project skeleton and CI

**Files:**
- Create: `pom.xml` (parent, packaging pom, modules `spring-audit-trail`, `example`), `spring-audit-trail/pom.xml`, `example/pom.xml`, Maven Wrapper files, `.gitignore`, `LICENSE`, `.github/workflows/ci.yml`, `jitpack.yml`
- Test: `spring-audit-trail/src/test/java/io/github/clizco/audittrail/SmokeTest.java`

**Interfaces:**
- Produces: buildable multi-module project; library deps: `spring-boot-autoconfigure`, `spring-orm`, `hibernate-core`, `spring-jdbc`, `jackson-databind` (Jackson 3 via Boot BOM); optional `spring-webmvc`, `jakarta.servlet-api` (provided), `spring-security-core`; test: `spring-boot-starter-test`, `spring-boot-starter-data-jpa`, `spring-boot-starter-web`, `spring-boot-starter-security`, `h2`, `testcontainers` (postgresql, junit-jupiter), `postgresql`.
- Root POM also configures `maven-source-plugin` and `maven-javadoc-plugin` (jar goals) and POM metadata: name, description, url `https://github.com/Clizco/spring-audit-trail`, MIT license, developer Abraham Gonzalez (id `Clizco`), SCM.

- [ ] **Step 1:** `git init`, generate the wrapper with a temporary Maven (e.g. `docker run --rm -v "$PWD":/w -w /w maven:3.9-eclipse-temurin-21 mvn -N wrapper:wrapper -Dmaven=3.9.11`), write the POMs.
- [ ] **Step 2:** Write `SmokeTest` asserting `true` so surefire runs.
- [ ] **Step 3:** Run `./mvnw -B verify` — Expected: `BUILD SUCCESS`, 1 test run.
- [ ] **Step 4:** `ci.yml`: on push/PR, `ubuntu-latest`, `actions/setup-java` temurin 21 with Maven cache, `./mvnw -B verify`. `jitpack.yml`: `jdk: [openjdk21]`, `install: ./mvnw -B -DskipTests install`.
- [ ] **Step 5:** Commit `chore: project skeleton, CI and JitPack config`.

---

### Task 2: Core model, redaction and naming

**Files:**
- Create in `spring-audit-trail/src/main/java/io/github/clizco/audittrail/`: `AuditAction.java`, `AuditActor.java`, `AuditEntry.java`, `annotation/AuditIgnore.java`, `annotation/AuditEntity.java`, `support/Redactor.java`, `support/EntityNames.java`
- Test: `support/RedactorTest.java`, `support/EntityNamesTest.java`

**Interfaces:**
- Produces:
  - `enum AuditAction { CREATE, UPDATE, DELETE }`
  - `record AuditActor(String id, String name)` with `static AuditActor system()` → `("SYSTEM", null)`
  - `record AuditEntry(String id, AuditAction action, String entityType, String entityId, String entityName, Map<String,Object> changes, AuditActor actor, String method, String path, String ip, String userAgent, Instant timestamp)`; `id` is a UUID string generated at creation (needed by the JDBC store). `changes` is an unmodifiable `LinkedHashMap`.
  - `@AuditIgnore` — `@Target({TYPE, FIELD}) @Retention(RUNTIME)`.
  - `@AuditEntity(String value)` — `@Target(TYPE)`, overrides entity type.
  - `final class Redactor { Redactor(Collection<String> extra); boolean isRedacted(String key); static final List<String> DEFAULTS; }`
  - `final class EntityNames { static String typeOf(Class<?> entityClass); static String nameOf(Map<String,Object> state, List<String> nameKeys); }`

- [ ] **Step 1: Write failing tests**

```java
// RedactorTest
assertThat(new Redactor(List.of()).isRedacted("user_password")).isTrue();
assertThat(new Redactor(List.of()).isRedacted("APIKEY")).isTrue();
assertThat(new Redactor(List.of()).isRedacted("status")).isFalse();
assertThat(new Redactor(List.of("iban")).isRedacted("ibanNumber")).isTrue();
// EntityNamesTest
assertThat(EntityNames.typeOf(ExitOrder.class)).isEqualTo("EXIT_ORDER");
assertThat(EntityNames.typeOf(Vehicle.class)).isEqualTo("VEHICLE");
assertThat(EntityNames.typeOf(Annotated.class)).isEqualTo("CUSTOM"); // @AuditEntity("CUSTOM")
assertThat(EntityNames.typeOf(HTTPClient.class)).isEqualTo("HTTP_CLIENT");
assertThat(EntityNames.nameOf(Map.of("plate","ABC-123","name","Truck"), List.of("name","title"))).isEqualTo("Truck");
assertThat(EntityNames.nameOf(Map.of("status","x"), List.of("name"))).isNull();
```

- [ ] **Step 2:** Run `./mvnw -B -pl spring-audit-trail test` — Expected: FAIL (classes missing).
- [ ] **Step 3:** Implement. `typeOf` handles acronyms (`HTTPClient` → `HTTP_CLIENT`). `nameOf` returns the first non-null value's `toString()`.
- [ ] **Step 4:** Run tests — Expected: PASS.
- [ ] **Step 5:** Commit `feat: audit entry model, redaction and entity naming`.

---

### Task 3: Store contracts and in-memory store

**Files:**
- Create: `store/AuditStore.java`, `store/AuditQueryStore.java`, `store/AuditFilter.java`, `store/AuditPage.java`, `store/InMemoryAuditStore.java`
- Test: `store/InMemoryAuditStoreTest.java`

**Interfaces:**
- Produces:
  - `interface AuditStore { void save(AuditEntry entry); default void saveAll(List<AuditEntry> entries) { entries.forEach(this::save); } }`
  - `interface AuditQueryStore extends AuditStore { AuditPage find(AuditFilter filter, int page, int size); }`
  - `record AuditFilter(String entityType, String entityId, String actorId, AuditAction action, Instant from, Instant to)` — null fields mean "any"; `static AuditFilter all()`.
  - `record AuditPage(List<AuditEntry> items, int page, int size, long total)`
  - `class InMemoryAuditStore implements AuditQueryStore { InMemoryAuditStore(int limit); }` — thread-safe, newest first, evicts oldest beyond `limit` (default 1000 set by auto-config).

- [ ] **Step 1: Failing tests:** `find_filtersByEntityTypeAndAction` (3 entries, filter `VEHICLE`+`DELETE` → 1); `find_returnsNewestFirstAndPaginates` (5 entries, page 0 size 2 → ids of 5th,4th; total 5); `save_evictsOldestBeyondLimit` (limit 2, save 3 → total 2, first gone); `find_filtersByTimeRange` (`from` inclusive, `to` exclusive).
- [ ] **Step 2:** Run — FAIL.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** Run — PASS.
- [ ] **Step 5:** Commit `feat: store contracts and in-memory store`.

---

### Task 4: JDBC store

**Files:**
- Create: `store/JdbcAuditStore.java`
- Test: `store/JdbcAuditStoreH2Test.java`, `store/JdbcAuditStorePostgresIT.java`

**Interfaces:**
- Consumes: `AuditQueryStore`, `AuditEntry`, `AuditFilter`, `AuditPage` (Task 3).
- Produces: `class JdbcAuditStore implements AuditQueryStore { JdbcAuditStore(JdbcTemplate jdbc, JsonMapper json, String table, boolean createTable); }`
- Table (portable DDL, `CREATE TABLE IF NOT EXISTS`, run once lazily before first write/read when `createTable`): `id VARCHAR(36) PRIMARY KEY, action VARCHAR(16), entity_type VARCHAR(128), entity_id VARCHAR(128), entity_name VARCHAR(255), changes TEXT, actor_id VARCHAR(128), actor_name VARCHAR(255), method VARCHAR(10), path VARCHAR(2048), ip VARCHAR(64), user_agent VARCHAR(512), created_at TIMESTAMP`. `changes` stored as JSON text via Jackson 3 `JsonMapper`. Table name validated against `[A-Za-z_][A-Za-z0-9_]*` (it is concatenated into SQL). `saveAll` uses `batchUpdate`.

- [ ] **Step 1: Failing tests (H2, plain `DriverManagerDataSource`):** `saveAndFind_roundTripsAllFields` (incl. nested `changes` map `{status:{old:"available",new:"in_workshop"}}`, actor, timestamp to millis); `createsTableOnFirstWrite`; `find_filtersAndPaginates` (same cases as Task 3); `rejectsUnsafeTableName` (`"audit; drop"` → `IllegalArgumentException`).
- [ ] **Step 2:** `JdbcAuditStorePostgresIT` with `@Testcontainers(disabledWithoutDocker = true)` and `postgres:17-alpine` running `saveAndFind_roundTripsAllFields` again. Configure failsafe in the library POM so `*IT` runs in `verify`.
- [ ] **Step 3:** Run — FAIL. Implement. Run `./mvnw -B -pl spring-audit-trail verify` — PASS (IT skipped if no Docker).
- [ ] **Step 4:** Commit `feat: JDBC audit store`.

---

### Task 5: Request and actor context

**Files:**
- Create: `context/AuditContext.java`, `context/AuditActorResolver.java`, `context/AuditContextCapturer.java`, `context/SecurityActorResolver.java`
- Test: `context/AuditContextCapturerTest.java`, `context/SecurityActorResolverTest.java`

**Interfaces:**
- Produces:
  - `record AuditContext(AuditActor actor, String method, String path, String ip, String userAgent)`; `static AuditContext system()` → `(AuditActor.system(), null, null, null, null)`.
  - `@FunctionalInterface interface AuditActorResolver { AuditActor resolve(); }` — returns `null` when unknown.
  - `class SecurityActorResolver implements AuditActorResolver` — authenticated, non-anonymous `Authentication` → `AuditActor(auth.getName(), auth.getName())`; otherwise `null`. Only instantiated by auto-config when `SecurityContextHolder` is on the classpath.
  - `class AuditContextCapturer { AuditContextCapturer(AuditActorResolver resolver /* nullable */); AuditContext capture(); }` — HTTP fields from `RequestContextHolder` when it is a `ServletRequestAttributes` (classpath-guarded; no web → system HTTP fields); `path` = request URI without query string; `ip` = `getRemoteAddr()` (document `ForwardedHeaderFilter` for proxies); actor = resolver result or `AuditActor.system()`.

- [ ] **Step 1: Failing tests:** with a bound `MockHttpServletRequest` (`PUT /vehicles/42?x=1`, remote `203.0.113.10`, `User-Agent: test`) and resolver returning `("7","ana")` → context matches exactly, path `/vehicles/42`; with no bound request and null resolver → `AuditContext.system()`; `SecurityActorResolver` with `AnonymousAuthenticationToken` → null, with `UsernamePasswordAuthenticationToken("ana", null, List.of())` → `("ana","ana")`.
- [ ] **Step 2:** Run — FAIL. Implement. Run — PASS.
- [ ] **Step 3:** Commit `feat: capture actor and request context`.

---

### Task 6: Per-transaction merging and the writer

**Files:**
- Create: `core/PendingChange.java`, `core/ChangeBuffer.java`, `core/AuditWriter.java`, `core/AuditErrorHandler.java`
- Test: `core/ChangeBufferTest.java`, `core/AuditWriterTest.java`

**Interfaces:**
- Consumes: `AuditEntry`, `AuditContext`, `AuditStore`.
- Produces:
  - `record PendingChange(AuditAction action, String entityType, String entityId, Map<String,Object> oldState, Map<String,Object> newState, String entityName, AuditContext context)` — states already flattened and redacted (Task 7 builds them).
  - `final class ChangeBuffer { void add(PendingChange c); List<AuditEntry> drain(Clock clock); }` — keyed by `entityType + ":" + entityId`, merge rules from the spec: CREATE+UPDATE → CREATE (final state); UPDATE+DELETE → DELETE; CREATE+DELETE → nothing; UPDATE+UPDATE → UPDATE (first old, last new); context and name from the last change. `drain` builds entries: CREATE `changes` = new state; DELETE `changes` = old state; UPDATE `changes` = `{field: {"old": o, "new": n}}` only for differing fields (`Objects.equals`), dropped if empty. Insertion order preserved.
  - `@FunctionalInterface interface AuditErrorHandler { void onError(Throwable error, List<AuditEntry> entries); }` — default logs at WARN via SLF4J/commons-logging.
  - `class AuditWriter implements DisposableBean { AuditWriter(AuditStore store, AuditErrorHandler onError, boolean async, int queueCapacity, Duration shutdownTimeout); void write(List<AuditEntry> entries); }` — async: single-thread `ThreadPoolExecutor` with `ArrayBlockingQueue(queueCapacity)`, daemon thread named `audit-trail-writer`; rejection → `onError(RejectedExecutionException, entries)`; store exceptions → `onError`; `destroy()` = `shutdown()` + `awaitTermination(shutdownTimeout)`. Sync: call store in caller thread, exceptions → `onError`. `write` never throws.

- [ ] **Step 1: Failing tests (ChangeBuffer):** one test per merge rule above; `update_withNoRealDifference_isDropped`; `update_onlyChangedFieldsInChanges` (old `{status:a, plate:X}`, new `{status:b, plate:X}` → `{status:{old:a,new:b}}`).
- [ ] **Step 2: Failing tests (AuditWriter):** `sync_storeFailure_goesToHandler_andDoesNotThrow`; `async_writesOnWriterThread` (capture `Thread.currentThread().getName()` = `audit-trail-writer`); `async_fullQueue_reportsRejection` (capacity 1, blocking store via `CountDownLatch`, third write → handler gets `RejectedExecutionException`); `destroy_drainsPendingEntries` (slow store, `destroy()` then all entries saved within timeout).
- [ ] **Step 3:** Run — FAIL. Implement. Run — PASS.
- [ ] **Step 4:** Commit `feat: per-transaction change merging and async writer`.

---

### Task 7: Hibernate integration and auto-configuration

**Files:**
- Create: `hibernate/StateExtractor.java`, `hibernate/AuditEventListener.java`, `hibernate/AuditListenerRegistrar.java`, `core/TransactionCollector.java`, `autoconfigure/AuditTrailProperties.java`, `autoconfigure/AuditTrailAutoConfiguration.java`, `src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`
- Test (under `src/test/java/.../it/`): `TestApplication.java`, entities `Vehicle` (id IDENTITY, `plate`, `status`, `mileage`, `@Embedded Address location` with `city`, `@ManyToOne(fetch = LAZY) Workshop workshop`, `@OneToMany List<Note> notes`, `String apiKey`, `@AuditIgnore String internalNotes`), `Workshop` (id, `name`), `Note`, `@AuditIgnore class Session`; `AuditTrailIntegrationTest.java`, `AuditTrailWebIntegrationTest.java`, `AuditTrailAutoConfigurationTest.java`

**Interfaces:**
- Consumes: everything from Tasks 2–6.
- Produces:
  - `AuditTrailProperties` (`@ConfigurationProperties("audit-trail")`): `enabled=true`, `redact=[]`, `nameKeys=[name,title,email,username,slug]`, `exclude=[]` (entity types), `async=true`, `queueCapacity=10000`, `shutdownTimeout=10s`, `store=auto|memory|jdbc` (`auto` = jdbc when a `DataSource` bean exists, else memory), `memory.limit=1000`, `jdbc.table=audit_logs`, `jdbc.createTable=true`.
  - Beans, each `@ConditionalOnMissingBean`: `AuditStore`, `AuditErrorHandler`, `AuditActorResolver` (Security one when `SecurityContextHolder` present), `AuditContextCapturer`, `AuditWriter`, `TransactionCollector`, `AuditListenerRegistrar`. Whole config `@ConditionalOnProperty(audit-trail.enabled, matchIfMissing=true)` and `@ConditionalOnClass(EntityManagerFactory, SessionFactory)`, ordered after Boot's Hibernate JPA auto-configuration.
  - `StateExtractor.extract(EntityPersister persister, Object[] state, SharedSessionContractImplementor session) → Map<String,Object>`: iterate `persister.getPropertyNames()/getPropertyTypes()`; skip `CollectionType`; skip fields annotated `@AuditIgnore`; skip keys where `Redactor.isRedacted`; `ComponentType` → flatten as `prefix.child`; `EntityType` → id via `persistenceUnitUtil.getIdentifier` for proxies (`HibernateProxy` → `getHibernateLazyInitializer().getIdentifier()`; never initialize); temporal values → ISO-8601 strings; enums → `name()`.
  - `AuditEventListener implements PostInsertEventListener, PostUpdateEventListener, PostDeleteEventListener` — skips `@AuditIgnore` classes and excluded types; builds `PendingChange` with `AuditContextCapturer.capture()` on the event thread; `requiresPostCommitHandling` returns false.
  - `TransactionCollector.collect(PendingChange)` — if `TransactionSynchronizationManager.isSynchronizationActive()`: bind one `ChangeBuffer` per transaction and register a synchronization whose `afterCommit` calls `writer.write(buffer.drain(clock))` (rollback discards); otherwise drain immediately.
  - `AuditListenerRegistrar implements SmartInitializingSingleton` — unwraps each `EntityManagerFactory` bean to `SessionFactoryImplementor` and `appendListeners` for POST_INSERT, POST_UPDATE, POST_DELETE via `EventListenerRegistry`. (Chosen over Boot customizer classes because it depends only on Hibernate/JPA APIs that are stable across Boot 4 module splits.)

- [ ] **Step 1: Failing integration tests** (`@SpringBootTest`, H2, `audit-trail.async=false`, `audit-trail.store=memory`; read via the `AuditQueryStore` bean):
  - `create_recordsGeneratedIdAndState` → one CREATE, `entityType=VEHICLE`, `entityId` = generated id, `entityName=null` unless a name key exists; `changes` contains `plate`, `status`, `location.city`, `workshop` (= workshop id); does **not** contain `apiKey`, `internalNotes`, `notes`.
  - `update_recordsOnlyRealDiff` → change `status` only → `changes == {status:{old:"available",new:"in_workshop"}}`.
  - `update_lazyManyToOne_doesNotInitializeProxy` → load vehicle in new tx, change `mileage`; assert `Hibernate.isInitialized(vehicle.getWorkshop())` is false after commit and no exception.
  - `createThenUpdateSameTx_singleCreate`; `rollback_writesNothing`; `ignoredEntity_notAudited`; `excludedType_notAudited` (`audit-trail.exclude=WORKSHOP`).
  - `storeFailure_doesNotBreakCommit` (test config replaces `AuditStore` with one that throws; repository save commits, handler bean records the error).
  - `noRequest_actorIsSystem`.
  - `outsideSpringTransaction_stillWritten` (persist via a plain `EntityManager` from `EntityManagerFactory.createEntityManager()` with a resource-local transaction → one CREATE entry).
- [ ] **Step 2: Failing web test** (`@SpringBootTest(webEnvironment = RANDOM_PORT)`, Security basic auth user `ana`, a test `@RestController` `PUT /vehicles/{id}`): entry has `actor.id=ana`, `method=PUT`, `path=/vehicles/{id}`, non-null `ip`, `userAgent` from the request.
- [ ] **Step 3: Failing auto-config tests** (`ApplicationContextRunner`): `disabled_registersNoBeans`; `withoutSecurityOnClasspath_usesNoResolver` (`FilteredClassLoader(SecurityContextHolder.class)`); `storeAuto_withDataSource_isJdbc`; `userStoreBean_winsOverDefault`.
- [ ] **Step 4:** Run — FAIL. Implement. Run `./mvnw -B verify` — PASS.
- [ ] **Step 5:** Commit `feat: Hibernate listeners and Spring Boot auto-configuration`.

---

### Task 8: Example application

**Files:**
- Create in `example/src/main/java/io/github/clizco/audittrail/example/`: `ExampleApplication.java`, `Vehicle.java`, `Workshop.java`, `VehicleRepository.java`, `WorkshopRepository.java`, `VehicleController.java`, `AuditLogController.java`, `SecurityConfig.java`; `example/src/main/resources/application.yml`, `application-postgres.yml`; `example/compose.yaml`; `example/requests.http`
- Test: `example/src/test/java/.../ExampleApplicationTest.java`

**Interfaces:**
- Consumes: library auto-config; `AuditQueryStore`, `AuditFilter`, `AuditPage`.
- Produces: REST API `GET/POST /vehicles`, `PUT/DELETE /vehicles/{id}`, `GET /audit-logs?entityType=&entityId=&actorId=&action=&page=0&size=20`; in-memory users `ana`/`ana-password` and `admin`/`admin-password` (`{noop}`, documented as demo-only); H2 by default with `audit-trail.store=jdbc`; profile `postgres` uses `compose.yaml` (`postgres:17-alpine`). Seed one workshop and two vehicles at startup **as user SYSTEM** (so the log shows a SYSTEM entry).

- [ ] **Step 1: Failing test:** `@SpringBootTest(RANDOM_PORT)` — as `ana`, PUT a vehicle status, then GET `/audit-logs?entityType=VEHICLE&action=UPDATE` returns one item with `actor.id == "ana"` and the status diff (async on; poll up to 5 s with Awaitility).
- [ ] **Step 2:** Run — FAIL. Implement. Run `./mvnw -B verify` — PASS. Manually `./mvnw -pl example spring-boot:run` and run `requests.http`; JSON looks like the README example.
- [ ] **Step 3:** Commit `feat: example fleet app`.

---

### Task 9: README

**Files:**
- Create: `README.md`

- [ ] **Step 1:** Write in English, same structure as express-audit-trail's README: badges (JitPack version `https://jitpack.io/v/Clizco/spring-audit-trail.svg`, CI, Java 21, Spring Boot 4, MIT); one-line pitch; real JSON entry copied from the example app's output; "Why" paragraph (sibling of the npm package, which came from a production fleet platform — no claims about this library's usage); Install (JitPack repo + dependency `com.github.Clizco.spring-audit-trail:spring-audit-trail:v0.1.0` for Maven and Gradle); Usage (zero config, `@AuditIgnore`, `@AuditEntity`); options table matching `AuditTrailProperties` exactly; Stores (memory, JDBC table schema, custom `AuditStore` 3-line example); Delivery guarantees (best-effort async, shutdown drain, sync mode); Limitations (collections not diffed, bulk JPQL/`@Modifying`/`deleteAllInBatch` not audited, proxies need `ForwardedHeaderFilter`); Running the example; License.
- [ ] **Step 2:** Verify every property name in the table exists in `AuditTrailProperties` (grep) and every code snippet compiles against the API (copy into a scratch test if unsure).
- [ ] **Step 3:** Commit `docs: README`.

---

### Task 10: Publish v0.1.0

Authorized by Abraham on 2026-12-01 (create public repo, push, tag, release, JitPack).

- [ ] **Step 1:** `gh repo create Clizco/spring-audit-trail --public --description "Automatic audit trail for Spring Boot: who changed what, when and from where — real Hibernate diffs, pluggable storage." --source . --push`; add topics `spring-boot, audit-log, audit-trail, hibernate, jpa, java, spring-boot-starter`.
- [ ] **Step 2:** Watch CI with `gh run watch` — Expected: success. Fix and push if not.
- [ ] **Step 3:** `git tag v0.1.0 && git push origin v0.1.0`; `gh release create v0.1.0 --title "v0.1.0" --notes` with a short feature list.
- [ ] **Step 4:** Trigger JitPack: `curl -s https://jitpack.io/api/builds/com.github.Clizco/spring-audit-trail/v0.1.0` until status `ok`; check log at `https://jitpack.io/com/github/Clizco/spring-audit-trail/v0.1.0/build.log`. Verify install from a throwaway project in the scratchpad that depends on the README coordinates and runs `./mvnw -q dependency:resolve`.
- [ ] **Step 5:** If JitPack coordinates differ for the multi-module build, fix the README install snippet, commit `docs: fix install coordinates`, push.
