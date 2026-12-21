package com.keyloop.scheduler.availability;

import com.keyloop.scheduler.api.AvailabilityRequest;
import com.keyloop.scheduler.catalog.CatalogRepository;
import com.keyloop.scheduler.common.ResourceNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class AvailabilityService {

    private final CatalogRepository catalogRepository;
    private final AppointmentRepository appointmentRepository;
    private final AppointmentRules appointmentRules;

    public AvailabilityService(
            CatalogRepository catalogRepository,
            AppointmentRepository appointmentRepository,
            AppointmentRules appointmentRules
    ) {
        this.catalogRepository = catalogRepository;
        this.appointmentRepository = appointmentRepository;
        this.appointmentRules = appointmentRules;
    }

    public AvailabilityView check(AvailabilityRequest request) {
        var dealership = catalogRepository.findDealership(request.dealershipId())
                .orElseThrow(() -> new ResourceNotFoundException("Dealership was not found."));
        var serviceType = catalogRepository.findService(request.dealershipId(), request.serviceTypeId())
                .orElseThrow(() -> new ResourceNotFoundException("Service is not offered at this dealership."));
        var interval = appointmentRules.normalize(
                dealership,
                serviceType,
                request.startsAt(),
                request.endsAt(),
                request.customServiceDescription()
        );

        var hours = appointmentRepository.findBusinessHours(request.dealershipId(), interval.localDate());
        if (hours.isEmpty() || !interval.fits(hours.get())) {
            return new AvailabilityView(
                    false,
                    interval.startsAt(),
                    interval.endsAt(),
                    interval.durationMinutes(),
                    "OUTSIDE_BUSINESS_HOURS"
            );
        }

        boolean available = appointmentRepository.hasAvailableResources(
                request.dealershipId(),
                request.serviceTypeId(),
                interval.startsAt(),
                interval.endsAt()
        );
        return new AvailabilityView(
                available,
                interval.startsAt(),
                interval.endsAt(),
                interval.durationMinutes(),
                available ? null : "NO_QUALIFIED_RESOURCE"
        );
    }
}
