package com.keyloop.scheduler.api;

import com.keyloop.scheduler.catalog.CatalogService;
import com.keyloop.scheduler.catalog.DealershipView;
import com.keyloop.scheduler.catalog.ServiceTypeView;
import com.keyloop.scheduler.catalog.VehicleView;
import jakarta.validation.constraints.NotNull;
import org.springframework.context.annotation.Profile;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@Validated
@RestController
@RequestMapping("/api/v1")
@Profile("local")
public class CatalogController {

    private final CatalogService catalogService;

    public CatalogController(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @GetMapping("/dealerships")
    public List<DealershipView> listDealerships() {
        return catalogService.findDealerships();
    }

    @GetMapping("/dealerships/{dealershipId}/services")
    public List<ServiceTypeView> listServices(@PathVariable UUID dealershipId) {
        return catalogService.findServices(dealershipId);
    }

    @GetMapping("/vehicles")
    public List<VehicleView> listVehicles(@RequestHeader("X-User-Id") @NotNull UUID customerId) {
        return catalogService.findVehicles(customerId);
    }
}
