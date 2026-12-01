package io.github.clizco.audittrail.it;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import java.time.Clock;

import io.github.clizco.audittrail.core.AuditErrorHandler;
import io.github.clizco.audittrail.core.AuditWriter;
import io.github.clizco.audittrail.core.PendingChange;
import io.github.clizco.audittrail.core.TransactionCollector;
import io.github.clizco.audittrail.it.TestApplication.Vehicle;
import io.github.clizco.audittrail.it.TestApplication.VehicleRepository;
import io.github.clizco.audittrail.it.TestApplication.Workshop;
import io.github.clizco.audittrail.it.TestApplication.WorkshopRepository;
import io.github.clizco.audittrail.store.AuditFilter;
import io.github.clizco.audittrail.store.AuditQueryStore;
import io.github.clizco.audittrail.store.AuditStore;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

import static org.assertj.core.api.Assertions.assertThat;

class AuditTrailOptionsIntegrationTest {

    @Nested
    @SpringBootTest(properties = { "audit-trail.async=false", "audit-trail.store=memory",
            "audit-trail.exclude=WORKSHOP" })
    class Excluded {

        @Autowired
        AuditQueryStore store;

        @Autowired
        WorkshopRepository workshops;

        @Autowired
        VehicleRepository vehicles;

        @Test
        void excludedType_notAudited() {
            Workshop workshop = workshops.save(new Workshop("Excluded"));
            vehicles.save(new Vehicle("EXC-001", "available", "Santander", workshop));

            assertThat(store.find(new AuditFilter("WORKSHOP", null, null, null, null, null), 0, 10).total()).isZero();
            assertThat(store.find(new AuditFilter("VEHICLE", null, null, null, null, null), 0, 10).total())
                    .isPositive();
        }
    }

    @Nested
    @SpringBootTest(properties = "audit-trail.async=false")
    class FailingStore {

        static final List<Throwable> ERRORS = new CopyOnWriteArrayList<>();

        @TestConfiguration
        static class Config {

            @Bean
            AuditStore failingStore() {
                return entry -> {
                    throw new IllegalStateException("audit db down");
                };
            }

            @Bean
            AuditErrorHandler recordingHandler() {
                return (error, entries) -> ERRORS.add(error);
            }
        }

        @Autowired
        VehicleRepository vehicles;

        @Test
        void storeFailure_doesNotBreakCommit() {
            Vehicle vehicle = vehicles.save(new Vehicle("ERR-001", "available", "Santander", null));

            assertThat(vehicles.findById(vehicle.getId())).isPresent();
            assertThat(ERRORS).isNotEmpty().allSatisfy(e -> assertThat(e).hasMessage("audit db down"));
        }
    }

    @Nested
    @SpringBootTest(properties = { "audit-trail.async=false", "audit-trail.store=memory" })
    class FailingListener {

        static final List<Throwable> ERRORS = new CopyOnWriteArrayList<>();

        @TestConfiguration
        static class Config {

            @Bean
            TransactionCollector explodingCollector(AuditWriter writer) {
                return new TransactionCollector(writer, Clock.systemUTC()) {
                    @Override
                    public void collect(PendingChange change) {
                        throw new IllegalStateException("listener bug");
                    }
                };
            }

            @Bean
            AuditErrorHandler recordingHandler() {
                return (error, entries) -> ERRORS.add(error);
            }
        }

        @Autowired
        VehicleRepository vehicles;

        @Test
        void listenerFailure_doesNotRollBackBusinessTransaction() {
            Vehicle vehicle = vehicles.save(new Vehicle("LST-001", "available", "Santander", null));

            assertThat(vehicles.findById(vehicle.getId())).isPresent();
            assertThat(ERRORS).isNotEmpty().allSatisfy(e -> assertThat(e).hasMessage("listener bug"));
        }
    }
}
