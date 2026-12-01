package io.github.clizco.audittrail.example;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;

@Entity
public class Vehicle {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false)
    private String plate;

    private String status;

    private int mileage;

    /** Recorded in the audit trail by id only; the proxy is never loaded for auditing. */
    @ManyToOne(fetch = FetchType.LAZY)
    private Workshop workshop;

    protected Vehicle() {
    }

    public Vehicle(String plate, String status, int mileage, Workshop workshop) {
        this.plate = plate;
        this.status = status;
        this.mileage = mileage;
        this.workshop = workshop;
    }

    public Long getId() {
        return id;
    }

    public String getPlate() {
        return plate;
    }

    public String getStatus() {
        return status;
    }

    public int getMileage() {
        return mileage;
    }

    public Workshop getWorkshop() {
        return workshop;
    }

    public void update(String plate, String status, int mileage, Workshop workshop) {
        this.plate = plate;
        this.status = status;
        this.mileage = mileage;
        this.workshop = workshop;
    }
}
