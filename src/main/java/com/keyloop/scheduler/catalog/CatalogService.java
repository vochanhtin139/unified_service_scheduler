package com.keyloop.scheduler.catalog;

import com.keyloop.scheduler.common.ResourceNotFoundException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
public class CatalogService {

    private final CatalogRepository catalogRepository;

    public CatalogService(CatalogRepository catalogRepository) {
        this.catalogRepository = catalogRepository;
    }

    public List<DealershipView> findDealerships() {
        return catalogRepository.findDealerships().stream()
                .map(Dealership::toView)
                .toList();
    }

    public List<ServiceTypeView> findServices(UUID dealershipId) {
        requireDealership(dealershipId);
        return catalogRepository.findServices(dealershipId).stream()
                .map(ServiceType::toView)
                .toList();
    }

    public List<VehicleView> findVehicles(UUID customerId) {
        requireCustomer(customerId);
        return catalogRepository.findVehicles(customerId).stream()
                .map(Vehicle::toView)
                .toList();
    }

    Dealership requireDealership(UUID dealershipId) {
        return catalogRepository.findDealership(dealershipId)
                .orElseThrow(() -> new ResourceNotFoundException("Dealership was not found."));
    }

    ServiceType requireService(UUID dealershipId, UUID serviceTypeId) {
        return catalogRepository.findService(dealershipId, serviceTypeId)
                .orElseThrow(() -> new ResourceNotFoundException("Service is not offered at this dealership."));
    }

    void requireCustomer(UUID customerId) {
        if (!catalogRepository.customerExists(customerId)) {
            throw new ResourceNotFoundException("Customer was not found.");
        }
    }

    void requireOwnedVehicle(UUID customerId, UUID vehicleId) {
        if (catalogRepository.findVehicle(vehicleId, customerId).isEmpty()) {
            throw new ResourceNotFoundException("Vehicle was not found for this customer.");
        }
    }
}
