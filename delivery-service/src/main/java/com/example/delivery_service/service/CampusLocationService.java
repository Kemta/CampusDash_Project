package com.example.delivery_service.service;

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

    @Transactional
    public LocationResponse create(LocationRequest request) {
        CampusLocation location = new CampusLocation(request.name().trim(), request.type(), isActive(request));
        return LocationResponse.from(locations.saveAndFlush(location));
    }

    @Transactional
    public LocationResponse update(Long id, LocationRequest request) {
        CampusLocation location = require(id);
        location.update(request.name().trim(), request.type(), isActive(request));
        return LocationResponse.from(locations.saveAndFlush(location));
    }

    /** A new delivery must go to an existing, active location. */
    @Transactional(readOnly = true)
    public CampusLocation requireActive(Long id) {
        CampusLocation location = require(id);
        if (!location.isActive()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "LOCATION_INACTIVE",
                    "Campus location " + id + " is not available for delivery.");
        }
        return location;
    }

    private CampusLocation require(Long id) {
        return locations.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                "LOCATION_NOT_FOUND", "Campus location " + id + " was not found."));
    }

    private static boolean isActive(LocationRequest request) {
        return request.active() == null || request.active();
    }
}
