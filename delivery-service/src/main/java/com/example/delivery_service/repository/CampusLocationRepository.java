package com.example.delivery_service.repository;

import com.example.delivery_service.model.CampusLocation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CampusLocationRepository extends JpaRepository<CampusLocation, Long> {

    List<CampusLocation> findAllByOrderByNameAsc();
}
