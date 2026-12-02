# spring-audit-trail

[![JitPack](https://jitpack.io/v/Clizco/spring-audit-trail.svg)](https://jitpack.io/#Clizco/spring-audit-trail)
[![CI](https://github.com/Clizco/spring-audit-trail/actions/workflows/ci.yml/badge.svg)](https://github.com/Clizco/spring-audit-trail/actions/workflows/ci.yml)
![Java 21](https://img.shields.io/badge/Java-21-orange)
![Spring Boot 4](https://img.shields.io/badge/Spring%20Boot-4-6db33f)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

Automatic audit trail for Spring Boot: **who** changed **what**, **when** and **from where** — real field-level
diffs from Hibernate, the authenticated user from Spring Security, and pluggable storage. Add the dependency and
every entity insert, update and delete is recorded.

```json
{
  "id": "e69a6596-6e1a-4341-ac06-8030350fb47b",
  "action": "UPDATE",
  "entityType": "VEHICLE",
  "entityId": "1",
  "entityName": "4821-KLM",
  "changes": {
    "mileage": { "old": 12400, "new": 12650 },
    "status": { "old": "available", "new": "in_workshop" }
  },
  "actor": { "id": "ana", "name": "ana" },
  "method": "PUT",
  "path": "/vehicles/1",
  "ip": "0:0:0:0:0:0:0:1",
  "userAgent": "curl/8.21.0",
  "timestamp": "2026-12-01T11:18:52.073551Z"
}
```

*(Real output of the [example app](example) after `PUT /vehicles/1` as user `ana`.)*

**Contents:** [Why](#why) · [Compared with Envers and Spring Data auditing](#compared-with-envers-and-spring-data-auditing) ·
[Install](#install) · [Usage](#usage) · [Options](#options) · [Stores](#stores) ·
[Delivery guarantees](#delivery-guarantees) · [Limitations](#limitations) · [Running the example](#running-the-example) ·
[Contributing](#contributing)

## Why

Sooner or later someone asks "who changed this, and what was it before?". Answering that by hand means sprinkling
logging calls through every service and keeping them in sync with the entities.

This library is the Spring Boot sibling of my npm package
[express-audit-trail](https://www.npmjs.com/package/express-audit-trail), which came out of building a fleet
management platform. Here the diff comes straight from Hibernate's own dirty checking, so it is the change that
actually reached the database — not what a controller thought it was sending.

- **Real diffs**: only the fields that changed, as `{ "old": ..., "new": ... }`.
- **One entry per entity per transaction**: create + update in the same transaction is a single `CREATE` with the
  final state; a rolled-back transaction writes nothing.
- **Never breaks your request**: entries are written after the commit, and a failing store is reported, not thrown.
- **Safe by default**: secret-looking fields (`password`, `token`, `apiKey`, …) never reach the log; lazy
  associations are recorded by id without being loaded.

## Compared with Envers and Spring Data auditing

|  | spring-audit-trail | Hibernate Envers | Spring Data JPA auditing |
|---|---|---|---|
| Keeps a history of changes | ✅ one entry per change | ✅ a revision per change | ❌ only the latest `@CreatedBy` / `@LastModifiedBy` / dates on the row |
| What is stored | only the changed fields, `{ old, new }` | a full snapshot of the entity, in one `_AUD` table per entity | four columns on your own table |
| Who made the change | ✅ from Spring Security, automatically | needs a custom `RevisionListener` | ✅ via an `AuditorAware` bean |
| HTTP context (method, path, IP, User-Agent) | ✅ automatic | ❌ | ❌ |
| Schema changes | one `audit_logs` table, created for you | one extra table per audited entity, plus `REVINFO` | extra columns on each entity |
| Setup | add the dependency | add the dependency and `@Audited` on each entity | `@EnableJpaAuditing` and annotations on each entity |
| Same transaction as your data | ❌ written after commit ([details](#delivery-guarantees)) | ✅ | ✅ |

Pick **Envers** when you need to rebuild an entity exactly as it was at a past revision, or the audit must commit
atomically with your data. Pick **spring-audit-trail** when you want a readable activity log — who changed which
fields, from where — with no per-entity setup.

## Install

Published through [JitPack](https://jitpack.io/#Clizco/spring-audit-trail). Requires Java 21+, Spring Boot 4 and
Hibernate (Spring Data JPA).

**Maven**

```xml
<repositories>
    <repository>
        <id>jitpack.io</id>
        <url>https://jitpack.io</url>
    </repository>
</repositories>

<dependency>
    <groupId>com.github.Clizco.spring-audit-trail</groupId>
    <artifactId>spring-audit-trail</artifactId>
    <version>v0.1.0</version>
</dependency>
```

**Gradle**

```kotlin
repositories {
    maven("https://jitpack.io")
}

dependencies {
    implementation("com.github.Clizco.spring-audit-trail:spring-audit-trail:v0.1.0")
}
```

## Usage

Nothing to configure: with the dependency on the classpath, every `@Entity` is audited. Inside an HTTP request the
entry gets the method, path, IP and User-Agent; with Spring Security, the authenticated user is the actor. Outside a
request (schedulers, startup data, batch jobs) the actor is `SYSTEM`.

Read the trail back by injecting `AuditQueryStore`:

```java
@GetMapping("/audit-logs")
AuditPage auditLogs(@RequestParam String entityId) {
    return store.find(new AuditFilter("VEHICLE", entityId, null, null, null, null), 0, 20);
}
```

Leave things out, or rename the entity type:

```java
@Entity
@AuditEntity("FLEET_VEHICLE")       // entityType in the log (default: class name in UPPER_SNAKE_CASE)
public class Vehicle {

    @AuditIgnore                    // this field is never recorded
    private String internalNotes;
}

@Entity
@AuditIgnore                        // this entity is never audited
public class LoginSession { }
```

Use your own notion of "who" with an `AuditActorResolver` bean:

```java
@Bean
AuditActorResolver actorResolver(CurrentUser currentUser) {
    return () -> new AuditActor(currentUser.id(), currentUser.displayName());
}
```

## Options

All under the `audit-trail` prefix.

| Property | Default | Description |
|---|---|---|
| `audit-trail.enabled` | `true` | Turn auditing on or off. |
| `audit-trail.redact` | `[]` | Extra field names to leave out, on top of the built-in ones (`password`, `passwd`, `token`, `accessToken`, `refreshToken`, `secret`, `authorization`, `apiKey`). Matching is case-insensitive and by substring. |
| `audit-trail.name-keys` | `[name, title, email, username, slug]` | Fields tried, in order, to fill `entityName`. |
| `audit-trail.exclude` | `[]` | Entity types (for example `WORKSHOP`) that are never audited. |
| `audit-trail.async` | `true` | Write entries on a background thread after the commit. `false` writes them synchronously after the commit. |
| `audit-trail.queue-capacity` | `10000` | Maximum entries waiting for the background writer. |
| `audit-trail.shutdown-timeout` | `10s` | How long shutdown waits for queued entries to be written. |
| `audit-trail.store` | `auto` | `auto` (JDBC when there is exactly one `DataSource`, memory otherwise), `memory` or `jdbc`. |
| `audit-trail.memory.limit` | `1000` | Entries kept by the in-memory store; the oldest are evicted first. |
| `audit-trail.jdbc.table` | `audit_logs` | Table used by the JDBC store. |
| `audit-trail.jdbc.create-table` | `true` | Create the table on first use if it does not exist. |

## Stores

**Memory** — keeps the latest `memory.limit` entries. Good for development and tests.

**JDBC** — writes to your application's `DataSource`. The table is created on first use (turn that off with
`jdbc.create-table=false` and manage it with Flyway/Liquibase). Each batch is written in its own short transaction,
and values longer than their column are truncated rather than rejected:

```sql
CREATE TABLE audit_logs (
    id          VARCHAR(36) PRIMARY KEY,
    action      VARCHAR(16)  NOT NULL,
    entity_type VARCHAR(128) NOT NULL,
    entity_id   VARCHAR(128),
    entity_name VARCHAR(255),
    changes     TEXT,          -- JSON
    actor_id    VARCHAR(128),
    actor_name  VARCHAR(255),
    method      VARCHAR(10),
    path        VARCHAR(2048),
    ip          VARCHAR(64),
    user_agent  VARCHAR(512),
    created_at  TIMESTAMP    NOT NULL
);
```

**Your own** — any `AuditStore` bean replaces the default. Only `save` is required:

```java
@Bean
AuditStore auditStore(KafkaTemplate<String, AuditEntry> kafka) {
    // kafka.send is asynchronous: its failures surface in the returned future, not in AuditErrorHandler.
    return entry -> kafka.send("audit-trail", entry.entityId(), entry);
}
```

Implement `AuditQueryStore` as well if you want to read entries back through the library.

## Delivery guarantees

Plainly: **best effort**.

- Inside a Spring-managed transaction (`@Transactional`, `TransactionTemplate`, Spring Data repositories), entries
  are only written after it **commits**; a rollback writes nothing, and a `REQUIRES_NEW` transaction is written or
  discarded on its own outcome.
- Changes made with no Spring transaction at all (for example a plain `EntityManager` with
  `em.getTransaction()`) are written immediately at flush, one entry per flush, even if that transaction later rolls
  back.
- With `async=true` (the default) they go to a bounded queue drained by one background thread. On a graceful
  shutdown the queue is drained for up to `shutdown-timeout`. **A crash can lose queued entries.**
- If the queue is full or the store throws, the entries go to the `AuditErrorHandler` (by default, a warning in the
  log). Your request is never blocked or failed by the audit trail. Define an `AuditErrorHandler` bean to send them
  somewhere else.
- `async=false` writes synchronously right after the commit, on the request thread.

If you need an audit log that is guaranteed to be consistent with your data (same transaction), this is not that
library.

## Limitations

- Collections (`@OneToMany`, `@ManyToMany`, element collections) are not diffed. A change to a collection alone
  produces no entry.
- Bulk operations bypass Hibernate's entity events and are **not audited**: JPQL/native `UPDATE`/`DELETE`,
  `@Modifying` queries and `deleteAllInBatch`.
- Associations are recorded by id only.
- Behind a reverse proxy, the IP is the proxy's unless you enable `ForwardedHeaderFilter`
  (`server.forward-headers-strategy=framework`).
- Only Hibernate is supported as the JPA provider.
- With several transaction managers, a transaction opened on one manager inside a transaction of another is grouped
  with the outer one.

## Running the example

The [example](example) is a small fleet API (vehicles and workshops) with two demo users — `ana` / `ana-password`
and `admin` / `admin-password` (plain-text, demo only).

```bash
./mvnw -pl example -am spring-boot:run
```

Then use [example/requests.http](example/requests.http), or:

```bash
curl -u ana:ana-password -X PUT localhost:8080/vehicles/1 \
  -H 'Content-Type: application/json' \
  -d '{"plate":"4821-KLM","status":"in_workshop","mileage":12650,"workshopId":1}'

curl -u ana:ana-password "localhost:8080/audit-logs?entityType=VEHICLE&entityId=1"
```

It uses H2 in memory by default. For PostgreSQL: `docker compose up -d` in `example/`, then run with
`--spring.profiles.active=postgres`.

## Contributing

Issues and pull requests are welcome — bug reports, new stores (MongoDB, Kafka, Elasticsearch…), collection
diffing, or docs fixes. Run `./mvnw verify` before opening a PR.

If `spring-audit-trail` saves you some time, a ⭐ on GitHub helps other developers find it.

## License

[MIT](LICENSE) © Abraham Gonzalez
