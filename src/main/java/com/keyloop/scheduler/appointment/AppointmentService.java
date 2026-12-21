package com.keyloop.scheduler.appointment;

import com.keyloop.scheduler.api.CreateAppointmentRequest;
import com.keyloop.scheduler.availability.AppointmentRepository;
import com.keyloop.scheduler.availability.AppointmentRules;
import com.keyloop.scheduler.availability.BusinessHours;
import com.keyloop.scheduler.availability.NormalizedAppointment;
import com.keyloop.scheduler.availability.ResourcePair;
import com.keyloop.scheduler.catalog.CatalogRepository;
import com.keyloop.scheduler.catalog.Dealership;
import com.keyloop.scheduler.catalog.ServiceType;
import com.keyloop.scheduler.common.BadRequestException;
import com.keyloop.scheduler.common.BookingConflictException;
import com.keyloop.scheduler.common.ResourceNotFoundException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class AppointmentService {

    private final CatalogRepository catalogRepository;
    private final AppointmentRepository appointmentRepository;
    private final AppointmentRules appointmentRules;
    private final TransactionTemplate transactionTemplate;

    public AppointmentService(
            CatalogRepository catalogRepository,
            AppointmentRepository appointmentRepository,
            AppointmentRules appointmentRules,
            PlatformTransactionManager transactionManager
    ) {
        this.catalogRepository = catalogRepository;
        this.appointmentRepository = appointmentRepository;
        this.appointmentRules = appointmentRules;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public AppointmentView create(
            UUID customerId,
            String idempotencyKey,
            CreateAppointmentRequest request
    ) {
        validateIdempotencyKey(idempotencyKey);
        requireCustomer(customerId);

        if (catalogRepository.findVehicle(request.vehicleId(), customerId).isEmpty()) {
            throw new ResourceNotFoundException("Vehicle was not found for this customer.");
        }

        Dealership dealership = catalogRepository.findDealership(request.dealershipId())
                .orElseThrow(() -> new ResourceNotFoundException("Dealership was not found."));
        ServiceType serviceType = catalogRepository.findService(request.dealershipId(), request.serviceTypeId())
                .orElseThrow(() -> new ResourceNotFoundException("Service is not offered at this dealership."));
        NormalizedAppointment interval = appointmentRules.normalize(
                dealership,
                serviceType,
                request.startsAt(),
                request.endsAt(),
                request.customServiceDescription()
        );
        BusinessHours hours = appointmentRepository.findBusinessHours(
                request.dealershipId(),
                interval.localDate()
        ).orElse(null);
        if (!interval.fits(hours)) {
            throw new BookingConflictException("The requested interval is outside dealership opening hours.");
        }

        AppointmentRecord appointment = transactionTemplate.execute(status -> {
            appointmentRepository.lockIdempotencyKey(customerId, idempotencyKey);
            var existing = appointmentRepository.findByIdempotencyKey(customerId, idempotencyKey);
            if (existing.isPresent()) {
                if (!sameRequest(
                        existing.get(),
                        customerId,
                        request,
                        serviceType,
                        interval
                )) {
                    throw new BookingConflictException(
                            "Idempotency-Key was already used with a different booking request."
                    );
                }
                return existing.get();
            }

            Set<ResourcePair> attemptedPairs = new HashSet<>();
            while (true) {
                List<ResourcePair> candidates = appointmentRepository.findAvailablePairs(
                        request.dealershipId(),
                        request.serviceTypeId(),
                        interval.startsAt(),
                        interval.endsAt()
                );
                ResourcePair pair = candidates.stream()
                        .filter(candidate -> !attemptedPairs.contains(candidate))
                        .findFirst()
                        .orElseThrow(() -> new BookingConflictException(
                                "The requested interval no longer has an eligible bay and technician."
                        ));

                Object savepoint = status.createSavepoint();
                try {
                    AppointmentDraft draft = new AppointmentDraft(
                            UUID.randomUUID(),
                            customerId,
                            request.vehicleId(),
                            request.dealershipId(),
                            request.serviceTypeId(),
                            serviceType.customService(),
                            interval.customServiceDescription(),
                            interval.durationMinutes(),
                            pair.serviceBayId(),
                            pair.technicianId(),
                            interval.startsAt(),
                            interval.endsAt(),
                            idempotencyKey
                    );
                    AppointmentRecord created = appointmentRepository.insert(draft);
                    status.releaseSavepoint(savepoint);
                    return created;
                } catch (DataIntegrityViolationException exception) {
                    status.rollbackToSavepoint(savepoint);
                    status.releaseSavepoint(savepoint);
                    if (!isExclusionViolation(exception)) {
                        throw exception;
                    }
                    attemptedPairs.add(pair);
                }
            }
        });

        if (appointment == null) {
            throw new IllegalStateException("Booking transaction completed without an appointment.");
        }
        return appointment.toView();
    }

    public List<AppointmentView> findForCustomer(UUID customerId) {
        requireCustomer(customerId);
        return appointmentRepository.findForCustomer(customerId).stream()
                .map(AppointmentRecord::toView)
                .toList();
    }

    public AppointmentView findForCustomer(UUID customerId, UUID appointmentId) {
        requireCustomer(customerId);
        return appointmentRepository.findForCustomer(customerId, appointmentId)
                .map(AppointmentRecord::toView)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment was not found for this customer."));
    }

    private void requireCustomer(UUID customerId) {
        if (!catalogRepository.customerExists(customerId)) {
            throw new ResourceNotFoundException("Customer was not found.");
        }
    }

    private static void validateIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()
                || idempotencyKey.trim().length() > 200) {
            throw new BadRequestException("Idempotency-Key must contain between 1 and 200 characters.");
        }
    }

    private static boolean sameRequest(
            AppointmentRecord existing,
            UUID customerId,
            CreateAppointmentRequest request,
            ServiceType serviceType,
            NormalizedAppointment interval
    ) {
        return existing.customerId().equals(customerId)
                && existing.vehicleId().equals(request.vehicleId())
                && existing.dealershipId().equals(request.dealershipId())
                && existing.serviceTypeId().equals(request.serviceTypeId())
                && existing.customService() == serviceType.customService()
                && java.util.Objects.equals(
                        existing.customServiceDescription(),
                        interval.customServiceDescription()
                )
                && existing.durationMinutes() == interval.durationMinutes()
                && existing.startsAt().equals(interval.startsAt())
                && existing.endsAt().equals(interval.endsAt());
    }

    private static boolean isExclusionViolation(Throwable exception) {
        Throwable current = exception;
        while (current != null) {
            if (current instanceof SQLException sqlException
                    && "23P01".equals(sqlException.getSQLState())) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }
}
