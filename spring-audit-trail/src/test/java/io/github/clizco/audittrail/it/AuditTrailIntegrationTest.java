package io.github.clizco.audittrail.it;

import java.util.List;
import java.util.Map;

import io.github.clizco.audittrail.AuditAction;
import io.github.clizco.audittrail.AuditActor;
import io.github.clizco.audittrail.AuditEntry;
import io.github.clizco.audittrail.it.TestApplication.Note;
import io.github.clizco.audittrail.it.TestApplication.NoteRepository;
import io.github.clizco.audittrail.it.TestApplication.Session;
import io.github.clizco.audittrail.it.TestApplication.SessionRepository;
import io.github.clizco.audittrail.it.TestApplication.Vehicle;
import io.github.clizco.audittrail.it.TestApplication.VehicleRepository;
import io.github.clizco.audittrail.it.TestApplication.Workshop;
import io.github.clizco.audittrail.it.TestApplication.WorkshopRepository;
import io.github.clizco.audittrail.store.AuditFilter;
import io.github.clizco.audittrail.store.AuditQueryStore;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = { "audit-trail.async=false", "audit-trail.store=memory" })
class AuditTrailIntegrationTest {

    @Autowired
    AuditQueryStore store;

    @Autowired
    VehicleRepository vehicles;

    @Autowired
    WorkshopRepository workshops;

    @Autowired
    SessionRepository sessions;

    @Autowired
    NoteRepository notes;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    EntityManagerFactory emf;

    private List<AuditEntry> entriesFor(String type, Object id) {
        return store.find(new AuditFilter(type, String.valueOf(id), null, null, null, null), 0, 100).items();
    }

    private Workshop newWorkshop() {
        return workshops.save(new Workshop("Main workshop"));
    }

    @Test
    void create_recordsGeneratedIdAndState() {
        Workshop workshop = newWorkshop();
        Vehicle vehicle = vehicles.save(new Vehicle("ABC-123", "available", "Santander", workshop));

        assertThat(vehicle.getId()).isNotNull();
        assertThat(entriesFor("VEHICLE", vehicle.getId())).singleElement().satisfies(e -> {
            assertThat(e.action()).isEqualTo(AuditAction.CREATE);
            assertThat(e.entityId()).isEqualTo(String.valueOf(vehicle.getId()));
            assertThat(e.changes()).containsEntry("plate", "ABC-123")
                    .containsEntry("status", "available")
                    .containsEntry("location.city", "Santander")
                    .containsEntry("workshop", String.valueOf(workshop.getId()))
                    .doesNotContainKeys("apiKey", "internalNotes", "notes", "id", "location.gateCode");
        });
    }

    @Test
    void create_entityNameComesFromNameKeys() {
        Workshop workshop = newWorkshop();

        assertThat(entriesFor("WORKSHOP", workshop.getId())).singleElement()
                .satisfies(e -> assertThat(e.entityName()).isEqualTo("Main workshop"));
    }

    @Test
    void update_recordsOnlyRealDiff() {
        Vehicle vehicle = vehicles.save(new Vehicle("UPD-001", "available", "Santander", newWorkshop()));
        tx.executeWithoutResult(s -> {
            Vehicle loaded = vehicles.findById(vehicle.getId()).orElseThrow();
            loaded.setStatus("in_workshop");
            loaded.setApiKey("rotated");
        });

        List<AuditEntry> updates = entriesFor("VEHICLE", vehicle.getId()).stream()
                .filter(e -> e.action() == AuditAction.UPDATE).toList();
        assertThat(updates).singleElement().satisfies(e -> assertThat(e.changes())
                .isEqualTo(Map.of("status", Map.of("old", "available", "new", "in_workshop"))));
    }

    @Test
    void update_lazyManyToOne_doesNotInitializeProxy() {
        Vehicle saved = vehicles.save(new Vehicle("LAZY-01", "available", "Santander", newWorkshop()));

        Vehicle updated = tx.execute(s -> {
            Vehicle loaded = vehicles.findById(saved.getId()).orElseThrow();
            loaded.setMileage(1500);
            return loaded;
        });

        assertThat(Hibernate.isInitialized(updated.getWorkshop())).isFalse();
        assertThat(entriesFor("VEHICLE", saved.getId())).filteredOn(e -> e.action() == AuditAction.UPDATE)
                .singleElement().satisfies(e -> assertThat(e.changes())
                        .isEqualTo(Map.of("mileage", Map.of("old", 0, "new", 1500))));
    }

    @Test
    void createThenUpdateSameTx_singleCreate() {
        Long id = tx.execute(s -> {
            Vehicle vehicle = vehicles.saveAndFlush(new Vehicle("TX-0001", "available", "Santander", null));
            vehicle.setStatus("sold");
            return vehicle.getId();
        });

        assertThat(entriesFor("VEHICLE", id)).singleElement().satisfies(e -> {
            assertThat(e.action()).isEqualTo(AuditAction.CREATE);
            assertThat(e.changes()).containsEntry("status", "sold");
        });
    }

    @Test
    void update_collectionOnlyChange_isNotAudited() {
        Vehicle vehicle = vehicles.save(new Vehicle("COL-001", "available", "Santander", null));
        Note note = notes.save(new Note("oil change"));
        tx.executeWithoutResult(s -> vehicles.findById(vehicle.getId()).orElseThrow().getNotes().add(note));

        assertThat(entriesFor("VEHICLE", vehicle.getId())).extracting(AuditEntry::action)
                .containsExactly(AuditAction.CREATE);
    }

    @Test
    void delete_recordsLastState() {
        Vehicle vehicle = vehicles.save(new Vehicle("DEL-001", "retired", "Santander", null));
        vehicles.deleteById(vehicle.getId());

        assertThat(entriesFor("VEHICLE", vehicle.getId())).filteredOn(e -> e.action() == AuditAction.DELETE)
                .singleElement().satisfies(e -> assertThat(e.changes()).containsEntry("status", "retired"));
    }

    @Test
    void rollback_writesNothing() {
        long before = store.find(AuditFilter.all(), 0, 1).total();

        tx.executeWithoutResult(s -> {
            vehicles.saveAndFlush(new Vehicle("RB-0001", "available", "Santander", null));
            s.setRollbackOnly();
        });

        assertThat(store.find(AuditFilter.all(), 0, 1).total()).isEqualTo(before);
    }

    @Test
    void requiresNew_innerRollback_outerCommit_auditsOnlyOuter() {
        TransactionTemplate inner = new TransactionTemplate(tx.getTransactionManager());
        inner.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        Long[] ids = new Long[2];

        tx.executeWithoutResult(s -> {
            ids[0] = vehicles.saveAndFlush(new Vehicle("RN-OUT1", "available", "Santander", null)).getId();
            inner.executeWithoutResult(i -> {
                ids[1] = vehicles.saveAndFlush(new Vehicle("RN-IN01", "available", "Santander", null)).getId();
                i.setRollbackOnly();
            });
        });

        assertThat(entriesFor("VEHICLE", ids[0])).hasSize(1);
        assertThat(entriesFor("VEHICLE", ids[1])).isEmpty();
    }

    @Test
    void requiresNew_innerCommit_outerRollback_auditsOnlyInner() {
        TransactionTemplate inner = new TransactionTemplate(tx.getTransactionManager());
        inner.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        Long[] ids = new Long[2];

        tx.executeWithoutResult(s -> {
            ids[0] = vehicles.saveAndFlush(new Vehicle("RN-OUT2", "available", "Santander", null)).getId();
            ids[1] = inner.execute(
                    i -> vehicles.saveAndFlush(new Vehicle("RN-IN02", "available", "Santander", null)).getId());
            s.setRollbackOnly();
        });

        assertThat(entriesFor("VEHICLE", ids[0])).isEmpty();
        assertThat(entriesFor("VEHICLE", ids[1])).hasSize(1);
    }

    @Test
    void ignoredEntity_notAudited() {
        Session session = sessions.save(new Session("abc"));

        assertThat(entriesFor("SESSION", session.hashCode())).isEmpty();
        assertThat(store.find(new AuditFilter("SESSION", null, null, null, null, null), 0, 10).total()).isZero();
    }

    @Test
    void noRequest_actorIsSystem() {
        Vehicle vehicle = vehicles.save(new Vehicle("SYS-001", "available", "Santander", null));

        assertThat(entriesFor("VEHICLE", vehicle.getId())).singleElement().satisfies(e -> {
            assertThat(e.actor()).isEqualTo(AuditActor.system());
            assertThat(e.method()).isNull();
            assertThat(e.path()).isNull();
        });
    }

    @Test
    void outsideSpringTransaction_stillWritten() {
        EntityManager em = emf.createEntityManager();
        Vehicle vehicle = new Vehicle("RAW-001", "available", "Santander", null);
        try {
            em.getTransaction().begin();
            em.persist(vehicle);
            em.getTransaction().commit();
        }
        finally {
            em.close();
        }

        assertThat(entriesFor("VEHICLE", vehicle.getId())).singleElement()
                .satisfies(e -> assertThat(e.action()).isEqualTo(AuditAction.CREATE));
    }
}
