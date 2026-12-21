package com.keyloop.scheduler.api;

import com.keyloop.scheduler.appointment.AppointmentService;
import com.keyloop.scheduler.appointment.AppointmentView;
import com.keyloop.scheduler.availability.AvailabilityService;
import com.keyloop.scheduler.availability.AvailabilityView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.List;
import java.util.UUID;

@Validated
@RestController
@RequestMapping("/api/v1")
@Profile("local")
public class AppointmentController {

    private final AvailabilityService availabilityService;
    private final AppointmentService appointmentService;

    public AppointmentController(
            AvailabilityService availabilityService,
            AppointmentService appointmentService
    ) {
        this.availabilityService = availabilityService;
        this.appointmentService = appointmentService;
    }

    @PostMapping("/availability")
    public AvailabilityView checkAvailability(@Valid @RequestBody AvailabilityRequest request) {
        return availabilityService.check(request);
    }

    @PostMapping("/appointments")
    public ResponseEntity<AppointmentView> createAppointment(
            @RequestHeader("X-User-Id") @NotNull UUID customerId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CreateAppointmentRequest request
    ) {
        AppointmentView appointment = appointmentService.create(customerId, idempotencyKey, request);
        var location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(appointment.id())
                .toUri();
        return ResponseEntity.created(location).body(appointment);
    }

    @GetMapping("/appointments")
    public List<AppointmentView> listAppointments(
            @RequestHeader("X-User-Id") @NotNull UUID customerId
    ) {
        return appointmentService.findForCustomer(customerId);
    }

    @GetMapping("/appointments/{appointmentId}")
    public ResponseEntity<AppointmentView> getAppointment(
            @RequestHeader("X-User-Id") @NotNull UUID customerId,
            @PathVariable UUID appointmentId
    ) {
        return ResponseEntity.status(HttpStatus.OK)
                .body(appointmentService.findForCustomer(customerId, appointmentId));
    }
}
