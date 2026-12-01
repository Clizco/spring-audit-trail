package io.github.clizco.audittrail.store;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

import io.github.clizco.audittrail.AuditAction;
import io.github.clizco.audittrail.AuditActor;
import io.github.clizco.audittrail.AuditEntry;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Stores entries in a relational table (default {@code audit_logs}). The DDL is portable across H2, PostgreSQL and
 * MySQL/MariaDB; {@code changes} is stored as JSON text.
 */
public class JdbcAuditStore implements AuditQueryStore {

    private static final Pattern SAFE_TABLE = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private static final TypeReference<LinkedHashMap<String, Object>> MAP = new TypeReference<>() {
    };
    private static final String COLUMNS = "id, action, entity_type, entity_id, entity_name, changes, actor_id, "
            + "actor_name, method, path, ip, user_agent, created_at";

    private final JdbcTemplate jdbc;
    private final JsonMapper json;
    private final String table;
    private final boolean createTable;
    private final AtomicBoolean tableReady = new AtomicBoolean();
    private final TransactionTemplate tx;

    public JdbcAuditStore(JdbcTemplate jdbc, JsonMapper json, String table, boolean createTable) {
        if (table == null || !SAFE_TABLE.matcher(table).matches()) {
            throw new IllegalArgumentException("Unsafe audit table name: " + table);
        }
        this.jdbc = jdbc;
        this.json = json;
        this.table = table;
        this.createTable = createTable;
        // Entries are written in their own short transaction, so they are committed whatever the pool's
        // auto-commit setting is, and never on the connection of the business transaction that just finished.
        this.tx = new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Cuts a value to its column width, so an oversized header or name can never make the insert fail. */
    private static String fit(String value, int width) {
        return (value == null || value.length() <= width) ? value : value.substring(0, width);
    }

    @Override
    public void save(AuditEntry entry) {
        saveAll(List.of(entry));
    }

    @Override
    public void saveAll(List<AuditEntry> entries) {
        if (entries.isEmpty()) {
            return;
        }
        ensureTable();
        String sql = "INSERT INTO " + table + " (" + COLUMNS + ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        tx.executeWithoutResult(status -> jdbc.batchUpdate(sql, entries, entries.size(), (ps, e) -> {
            ps.setString(1, e.id());
            ps.setString(2, e.action().name());
            ps.setString(3, fit(e.entityType(), 128));
            ps.setString(4, fit(e.entityId(), 128));
            ps.setString(5, fit(e.entityName(), 255));
            ps.setString(6, json.writeValueAsString(e.changes()));
            ps.setString(7, fit(e.actor().id(), 128));
            ps.setString(8, fit(e.actor().name(), 255));
            ps.setString(9, fit(e.method(), 10));
            ps.setString(10, fit(e.path(), 2048));
            ps.setString(11, fit(e.ip(), 64));
            ps.setString(12, fit(e.userAgent(), 512));
            ps.setTimestamp(13, Timestamp.from(e.timestamp()));
        }));
    }

    @Override
    public AuditPage find(AuditFilter filter, int page, int size) {
        ensureTable();
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> args = new ArrayList<>();
        condition(where, args, "entity_type = ?", filter.entityType());
        condition(where, args, "entity_id = ?", filter.entityId());
        condition(where, args, "actor_id = ?", filter.actorId());
        condition(where, args, "action = ?", filter.action() == null ? null : filter.action().name());
        condition(where, args, "created_at >= ?", filter.from() == null ? null : Timestamp.from(filter.from()));
        condition(where, args, "created_at < ?", filter.to() == null ? null : Timestamp.from(filter.to()));

        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM " + table + where, Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add((long) page * size);
        List<AuditEntry> items = jdbc.query("SELECT " + COLUMNS + " FROM " + table + where
                + " ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?", this::mapRow, pageArgs.toArray());
        return new AuditPage(items, page, size, total == null ? 0 : total);
    }

    private static void condition(StringBuilder where, List<Object> args, String clause, Object value) {
        if (value != null) {
            where.append(" AND ").append(clause);
            args.add(value);
        }
    }

    private AuditEntry mapRow(ResultSet rs, int rowNum) throws SQLException {
        String changes = rs.getString("changes");
        Map<String, Object> parsed = (changes == null) ? Map.of() : json.readValue(changes, MAP);
        return new AuditEntry(rs.getString("id"), AuditAction.valueOf(rs.getString("action")),
                rs.getString("entity_type"), rs.getString("entity_id"), rs.getString("entity_name"), parsed,
                new AuditActor(rs.getString("actor_id"), rs.getString("actor_name")), rs.getString("method"),
                rs.getString("path"), rs.getString("ip"), rs.getString("user_agent"),
                rs.getTimestamp("created_at").toInstant());
    }

    private void ensureTable() {
        if (!createTable || tableReady.get()) {
            return;
        }
        synchronized (tableReady) {
            if (tableReady.get()) {
                return;
            }
            tx.executeWithoutResult(status -> jdbc.execute("CREATE TABLE IF NOT EXISTS " + table + " ("
                    + "id VARCHAR(36) PRIMARY KEY, "
                    + "action VARCHAR(16) NOT NULL, "
                    + "entity_type VARCHAR(128) NOT NULL, "
                    + "entity_id VARCHAR(128), "
                    + "entity_name VARCHAR(255), "
                    + "changes TEXT, "
                    + "actor_id VARCHAR(128), "
                    + "actor_name VARCHAR(255), "
                    + "method VARCHAR(10), "
                    + "path VARCHAR(2048), "
                    + "ip VARCHAR(64), "
                    + "user_agent VARCHAR(512), "
                    + "created_at TIMESTAMP NOT NULL)"));
            tableReady.set(true);
        }
    }
}
