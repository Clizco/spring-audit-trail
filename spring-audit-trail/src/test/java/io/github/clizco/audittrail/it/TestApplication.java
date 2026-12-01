package io.github.clizco.audittrail.it;

import java.util.ArrayList;
import java.util.List;

import io.github.clizco.audittrail.annotation.AuditIgnore;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@SpringBootApplication
@EnableJpaRepositories(considerNestedRepositories = true)
public class TestApplication {

    @Entity
    public static class Workshop {

        @Id
        @GeneratedValue(strategy = GenerationType.IDENTITY)
        private Long id;

        private String name;

        protected Workshop() {
        }

        public Workshop(String name) {
            this.name = name;
        }

        public Long getId() {
            return id;
        }

        public void setName(String name) {
            this.name = name;
        }
    }

    @Embeddable
    public static class Address {

        private String city;

        @AuditIgnore
        private String gateCode;

        protected Address() {
        }

        public Address(String city) {
            this.city = city;
            this.gateCode = "4321";
        }
    }

    @Entity
    public static class Note {

        @Id
        @GeneratedValue(strategy = GenerationType.IDENTITY)
        private Long id;

        private String text;

        protected Note() {
        }

        public Note(String text) {
            this.text = text;
        }
    }

    @Entity
    public static class Vehicle {

        @Id
        @GeneratedValue(strategy = GenerationType.IDENTITY)
        private Long id;

        private String plate;

        private String status;

        private Integer mileage;

        @Embedded
        private Address location;

        @ManyToOne(fetch = FetchType.LAZY)
        private Workshop workshop;

        @OneToMany
        private List<Note> notes = new ArrayList<>();

        private String apiKey;

        @AuditIgnore
        private String internalNotes;

        protected Vehicle() {
        }

        public Vehicle(String plate, String status, String city, Workshop workshop) {
            this.plate = plate;
            this.status = status;
            this.mileage = 0;
            this.location = new Address(city);
            this.workshop = workshop;
            this.apiKey = "secret-key";
            this.internalNotes = "do not audit";
        }

        public Long getId() {
            return id;
        }

        public Workshop getWorkshop() {
            return workshop;
        }

        public void setStatus(String status) {
            this.status = status;
        }

        public void setMileage(Integer mileage) {
            this.mileage = mileage;
        }

        public void setApiKey(String apiKey) {
            this.apiKey = apiKey;
        }

        public List<Note> getNotes() {
            return notes;
        }
    }

    @Entity
    @AuditIgnore
    public static class Session {

        @Id
        @GeneratedValue(strategy = GenerationType.IDENTITY)
        private Long id;

        private String token;

        protected Session() {
        }

        public Session(String token) {
            this.token = token;
        }
    }

    public interface VehicleRepository extends JpaRepository<Vehicle, Long> {
    }

    public interface WorkshopRepository extends JpaRepository<Workshop, Long> {
    }

    public interface SessionRepository extends JpaRepository<Session, Long> {
    }

    public interface NoteRepository extends JpaRepository<Note, Long> {
    }
}
