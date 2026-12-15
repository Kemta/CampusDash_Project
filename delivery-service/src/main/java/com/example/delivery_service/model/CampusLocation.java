package com.example.delivery_service.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A fixed campus delivery point (FR-29). A location is deactivated rather than deleted, because deliveries refer
 * to it; inactive locations cannot be used for new deliveries.
 */
@Entity
@Table(name = "campus_locations")
public class CampusLocation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30)
    private LocationType type;

    @Column(nullable = false)
    private boolean active;

    protected CampusLocation() {
    }

    public CampusLocation(String name, LocationType type, boolean active) {
        update(name, type, active);
    }

    public void update(String name, LocationType type, boolean active) {
        this.name = name;
        this.type = type;
        this.active = active;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public LocationType getType() {
        return type;
    }

    public boolean isActive() {
        return active;
    }
}
