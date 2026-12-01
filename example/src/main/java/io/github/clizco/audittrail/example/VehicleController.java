package io.github.clizco.audittrail.example;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/vehicles")
public class VehicleController {

    public record VehicleRequest(@NotBlank String plate, @NotBlank String status, @Min(0) int mileage,
            Long workshopId) {
    }

    public record VehicleView(Long id, String plate, String status, int mileage, Long workshopId) {

        static VehicleView of(Vehicle vehicle) {
            Workshop workshop = vehicle.getWorkshop();
            return new VehicleView(vehicle.getId(), vehicle.getPlate(), vehicle.getStatus(), vehicle.getMileage(),
                    (workshop == null) ? null : workshop.getId());
        }
    }

    private final VehicleRepository vehicles;

    private final WorkshopRepository workshops;

    public VehicleController(VehicleRepository vehicles, WorkshopRepository workshops) {
        this.vehicles = vehicles;
        this.workshops = workshops;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<VehicleView> list() {
        return vehicles.findAll().stream().map(VehicleView::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public VehicleView create(@Valid @RequestBody VehicleRequest request) {
        Vehicle vehicle = new Vehicle(request.plate(), request.status(), request.mileage(),
                workshop(request.workshopId()));
        return VehicleView.of(vehicles.save(vehicle));
    }

    @PutMapping("/{id}")
    @Transactional
    public VehicleView update(@PathVariable Long id, @Valid @RequestBody VehicleRequest request) {
        Vehicle vehicle = vehicles.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        vehicle.update(request.plate(), request.status(), request.mileage(), workshop(request.workshopId()));
        return VehicleView.of(vehicle);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void delete(@PathVariable Long id) {
        if (!vehicles.existsById(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        vehicles.deleteById(id);
    }

    private Workshop workshop(Long id) {
        return (id == null) ? null : workshops.getReferenceById(id);
    }
}
