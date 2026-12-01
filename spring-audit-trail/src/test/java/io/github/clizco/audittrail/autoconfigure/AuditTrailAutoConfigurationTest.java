package io.github.clizco.audittrail.autoconfigure;

import java.util.UUID;

import javax.sql.DataSource;

import io.github.clizco.audittrail.context.AuditActorResolver;
import io.github.clizco.audittrail.core.AuditWriter;
import io.github.clizco.audittrail.store.AuditQueryStore;
import io.github.clizco.audittrail.store.AuditStore;
import io.github.clizco.audittrail.store.InMemoryAuditStore;
import io.github.clizco.audittrail.store.JdbcAuditStore;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;

class AuditTrailAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(AuditTrailAutoConfiguration.class));

    @Test
    void disabled_registersNoBeans() {
        runner.withPropertyValues("audit-trail.enabled=false")
                .run(ctx -> assertThat(ctx).doesNotHaveBean(AuditWriter.class).doesNotHaveBean(AuditStore.class));
    }

    @Test
    void withoutDataSource_usesMemoryStore() {
        runner.run(ctx -> assertThat(ctx).getBean(AuditStore.class).isInstanceOf(InMemoryAuditStore.class));
    }

    @Test
    void storeAuto_withDataSource_isJdbc() {
        runner.withBean(DataSource.class,
                () -> new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID(), "sa", ""))
                .run(ctx -> assertThat(ctx).getBean(AuditStore.class).isInstanceOf(JdbcAuditStore.class));
    }

    @Test
    void storeMemory_overridesDataSource() {
        runner.withPropertyValues("audit-trail.store=memory")
                .withBean(DataSource.class,
                        () -> new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID(), "sa", ""))
                .run(ctx -> assertThat(ctx).getBean(AuditStore.class).isInstanceOf(InMemoryAuditStore.class));
    }

    @Test
    void defaultStore_canBeInjectedAsQueryStore() {
        runner.withUserConfiguration(NeedsQueryStore.class)
                .run(ctx -> assertThat(ctx).hasNotFailed().hasSingleBean(QueryStoreUser.class));
    }

    record QueryStoreUser(AuditQueryStore store) {
    }

    @Configuration(proxyBeanMethods = false)
    static class NeedsQueryStore {

        @Bean
        QueryStoreUser queryStoreUser(AuditQueryStore store) {
            return new QueryStoreUser(store);
        }
    }

    @Test
    void userStoreBean_winsOverDefault() {
        AuditStore custom = entry -> {
        };
        runner.withBean(AuditStore.class, () -> custom)
                .run(ctx -> assertThat(ctx).getBean(AuditStore.class).isSameAs(custom));
    }

    @Test
    void withSecurityOnClasspath_registersResolver() {
        runner.run(ctx -> assertThat(ctx).hasSingleBean(AuditActorResolver.class));
    }

    @Test
    void withoutSecurityOnClasspath_usesNoResolver() {
        runner.withClassLoader(new FilteredClassLoader(SecurityContextHolder.class))
                .run(ctx -> assertThat(ctx).hasNotFailed().doesNotHaveBean(AuditActorResolver.class));
    }
}
