package io.github.clizco.audittrail.autoconfigure;

import java.time.Clock;

import javax.sql.DataSource;

import io.github.clizco.audittrail.context.AuditActorResolver;
import io.github.clizco.audittrail.context.AuditContextCapturer;
import io.github.clizco.audittrail.context.SecurityActorResolver;
import io.github.clizco.audittrail.core.AuditErrorHandler;
import io.github.clizco.audittrail.core.AuditWriter;
import io.github.clizco.audittrail.core.TransactionCollector;
import io.github.clizco.audittrail.hibernate.AuditEventListener;
import io.github.clizco.audittrail.hibernate.AuditListenerRegistrar;
import io.github.clizco.audittrail.hibernate.StateExtractor;
import io.github.clizco.audittrail.store.AuditQueryStore;
import io.github.clizco.audittrail.store.AuditStore;
import io.github.clizco.audittrail.store.InMemoryAuditStore;
import io.github.clizco.audittrail.store.JdbcAuditStore;
import io.github.clizco.audittrail.support.Redactor;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/** Wires the audit trail into a Spring Boot application that uses Hibernate. */
@AutoConfiguration(afterName = { "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
        "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration" })
@ConditionalOnClass({ EntityManagerFactory.class, SessionFactory.class })
@ConditionalOnProperty(prefix = "audit-trail", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(AuditTrailProperties.class)
public class AuditTrailAutoConfiguration {

    /** Declared as {@link AuditQueryStore} so applications can inject it to read the trail back. */
    @Bean
    @ConditionalOnMissingBean(AuditStore.class)
    AuditQueryStore auditStore(AuditTrailProperties properties, ObjectProvider<DataSource> dataSource,
            ObjectProvider<JsonMapper> jsonMapper) {
        DataSource ds = dataSource.getIfUnique();
        boolean jdbc = switch (properties.getStore()) {
            case JDBC -> true;
            case MEMORY -> false;
            case AUTO -> ds != null;
        };
        if (!jdbc) {
            return new InMemoryAuditStore(properties.getMemory().getLimit());
        }
        if (ds == null) {
            throw new IllegalStateException("audit-trail.store=jdbc needs a single DataSource bean");
        }
        return new JdbcAuditStore(new JdbcTemplate(ds), jsonMapper.getIfAvailable(() -> JsonMapper.builder().build()),
                properties.getJdbc().getTable(), properties.getJdbc().isCreateTable());
    }

    @Bean
    @ConditionalOnMissingBean
    AuditErrorHandler auditErrorHandler() {
        return AuditErrorHandler.logging();
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "org.springframework.security.core.context.SecurityContextHolder")
    static class SecurityConfiguration {

        @Bean
        @ConditionalOnMissingBean
        AuditActorResolver auditActorResolver() {
            return new SecurityActorResolver();
        }
    }

    @Bean
    @ConditionalOnMissingBean
    AuditContextCapturer auditContextCapturer(ObjectProvider<AuditActorResolver> resolver) {
        return new AuditContextCapturer(resolver.getIfUnique());
    }

    @Bean
    @ConditionalOnMissingBean
    AuditWriter auditWriter(AuditStore store, AuditErrorHandler errorHandler, AuditTrailProperties properties) {
        return new AuditWriter(store, errorHandler, properties.isAsync(), properties.getQueueCapacity(),
                properties.getShutdownTimeout());
    }

    @Bean
    @ConditionalOnMissingBean
    TransactionCollector auditTransactionCollector(AuditWriter writer) {
        return new TransactionCollector(writer, Clock.systemUTC());
    }

    @Bean
    @ConditionalOnMissingBean
    AuditListenerRegistrar auditListenerRegistrar(ObjectProvider<EntityManagerFactory> factories,
            AuditContextCapturer capturer, TransactionCollector collector, AuditErrorHandler errorHandler,
            AuditTrailProperties properties) {
        StateExtractor extractor = new StateExtractor(new Redactor(properties.getRedact()));
        AuditEventListener listener = new AuditEventListener(extractor, capturer, collector,
                properties.getNameKeys(), properties.getExclude(), errorHandler);
        return new AuditListenerRegistrar(factories, listener);
    }
}
