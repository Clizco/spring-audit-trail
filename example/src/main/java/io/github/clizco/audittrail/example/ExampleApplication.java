package io.github.clizco.audittrail.example;

import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class ExampleApplication {

    public static void main(String[] args) {
        SpringApplication.run(ExampleApplication.class, args);
    }

    /** Seed data. It runs outside any HTTP request, so the audit trail records it as SYSTEM. */
    @Bean
    ApplicationRunner seed(WorkshopRepository workshops, VehicleRepository vehicles) {
        return args -> {
            if (workshops.count() > 0) {
                return;
            }
            Workshop main = workshops.save(new Workshop("Downtown workshop"));
            vehicles.save(new Vehicle("4821-KLM", "available", 12_400, main));
            vehicles.save(new Vehicle("7310-BXR", "in_route", 88_150, null));
        };
    }
}
