package com.example.restaurant_service.model;

import jakarta.persistence.*;

@Entity
@Table(name = "restaurants")
public class Restaurant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false)
    public String name;

    public String description;

    // where on campus it is (class diagram)
    public String location;

    // true = accepts new orders (FR-10)
    @Column(name = "is_open", nullable = false)
    public boolean open;

    // false = deactivated by the admin (FR-11)
    @Column(nullable = false)
    public boolean active;

    /** For the audit log. */
    public String describe() {
        return "name=" + name + ", description=" + description + ", location=" + location
                + ", open=" + open + ", active=" + active;
    }
}
