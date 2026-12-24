package com.example.delivery_service.service;

import com.example.campusdashcommon.Atomic;
import com.example.campusdashcommon.AuditedAction;
import com.example.campusdashcommon.ApiException;
import com.example.delivery_service.dto.Contracts.LocationRequest;
import com.example.delivery_service.dto.Contracts.LocationResponse;
import com.example.delivery_service.model.CampusLocation;
import com.example.delivery_service.repository.CampusLocationRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** The list of campus delivery locations, managed by the admin (FR-29). Names are unique (database constraint). */
@Service
public class CampusLocationService {

    private final CampusLocationRepository locations;

    public CampusLocationService(CampusLocationRepository locations) {
        this.locations = locations;
    }

    @Transactional(readOnly = true)
    public List<LocationResponse> list() {
        return locations.findAllByOrderByNameAsc().stream().map(LocationResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public LocationResponse get(Long id) {
        return LocationResponse.from(require(id));
    }

    @Atomic
    @AuditedAction(action = "LOCATION_CREATED", target = "CAMPUS_LOCATION", id = "#result.id()")
    public LocationResponse create(LocationRequest request) {
        CampusLocation location = new CampusLocation(request.name().trim(), request.type(), isActive(request));
        return LocationResponse.from(locations.saveAndFlush(location));
    }

    @Atomic
    @AuditedAction(action = "LOCATION_UPDATED", target = "CAMPUS_LOCATION", id = "#id",
            before = "@campusLocationService.get(#id)")
    public LocationResponse update(Long id, LocationRequest request) {
        CampusLocation location = require(id);
        location.update(request.name().trim(), request.type(), isActive(request));
        return LocationResponse.from(locations.saveAndFlush(location));
    }

    /** order-service checks that a location is active when the order is placed; here it only has to exist. */
    public     CampusLocation require(Long id) {
        return locations.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                "LOCATION_NOT_FOUND", "Campus location " + id + " was not found."));
    }

    private static boolean isActive(LocationRequest request) {
        return request.active() == null || request.active();
    }
}
