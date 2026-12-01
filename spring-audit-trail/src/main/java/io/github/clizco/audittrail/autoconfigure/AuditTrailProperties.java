package io.github.clizco.audittrail.autoconfigure;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Configuration under the {@code audit-trail} prefix. */
@ConfigurationProperties("audit-trail")
public class AuditTrailProperties {

    /** Whether auditing is enabled. */
    private boolean enabled = true;

    /** Extra field names to leave out of every entry, on top of the built-in secret-like names. */
    private List<String> redact = new ArrayList<>();

    /** Fields tried, in order, to give each entry a human-readable entity name. */
    private List<String> nameKeys = new ArrayList<>(List.of("name", "title", "email", "username", "slug"));

    /** Entity types (for example VEHICLE) that are never audited. */
    private List<String> exclude = new ArrayList<>();

    /** Whether entries are written on a background thread after the commit. */
    private boolean async = true;

    /** Maximum number of entries waiting for the background writer. */
    private int queueCapacity = 10_000;

    /** How long shutdown waits for queued entries to be written. */
    private Duration shutdownTimeout = Duration.ofSeconds(10);

    /** Where entries are stored: AUTO picks JDBC when a DataSource exists, memory otherwise. */
    private StoreType store = StoreType.AUTO;

    private final Memory memory = new Memory();

    private final Jdbc jdbc = new Jdbc();

    public enum StoreType {
        AUTO, MEMORY, JDBC
    }

    public static class Memory {

        /** Maximum number of entries kept; the oldest are evicted first. */
        private int limit = 1000;

        public int getLimit() {
            return limit;
        }

        public void setLimit(int limit) {
            this.limit = limit;
        }
    }

    public static class Jdbc {

        /** Table the entries are written to. */
        private String table = "audit_logs";

        /** Whether the table is created on first use when it does not exist. */
        private boolean createTable = true;

        public String getTable() {
            return table;
        }

        public void setTable(String table) {
            this.table = table;
        }

        public boolean isCreateTable() {
            return createTable;
        }

        public void setCreateTable(boolean createTable) {
            this.createTable = createTable;
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public List<String> getRedact() {
        return redact;
    }

    public void setRedact(List<String> redact) {
        this.redact = redact;
    }

    public List<String> getNameKeys() {
        return nameKeys;
    }

    public void setNameKeys(List<String> nameKeys) {
        this.nameKeys = nameKeys;
    }

    public List<String> getExclude() {
        return exclude;
    }

    public void setExclude(List<String> exclude) {
        this.exclude = exclude;
    }

    public boolean isAsync() {
        return async;
    }

    public void setAsync(boolean async) {
        this.async = async;
    }

    public int getQueueCapacity() {
        return queueCapacity;
    }

    public void setQueueCapacity(int queueCapacity) {
        this.queueCapacity = queueCapacity;
    }

    public Duration getShutdownTimeout() {
        return shutdownTimeout;
    }

    public void setShutdownTimeout(Duration shutdownTimeout) {
        this.shutdownTimeout = shutdownTimeout;
    }

    public StoreType getStore() {
        return store;
    }

    public void setStore(StoreType store) {
        this.store = store;
    }

    public Memory getMemory() {
        return memory;
    }

    public Jdbc getJdbc() {
        return jdbc;
    }
}
