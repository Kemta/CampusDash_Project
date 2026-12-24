package com.example.user_service.model;

import com.example.campusdashcommon.Role;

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

/** A CampusDash account. The table is "users" because "user" is a reserved word in SQL. */
@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 20)
    private String campusId;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, unique = true, length = 150)
    private String email;

    @Column(nullable = false, length = 100)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30)
    private Role role;

    /** Only for role CUSTOMER, otherwise null. */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 20)
    private CustomerType customerType;

    /** Only for role RESTAURANT_STAFF, otherwise null. */
    private Long restaurantId;

    @Column(nullable = false)
    private boolean active = true;

    @Column
    private java.time.Instant deletedAt;


    protected User() {
    }

    private User(String campusId, String name, String email, String passwordHash, Role role) {
        this.campusId = campusId;
        this.name = name;
        this.email = email;
        this.passwordHash = passwordHash;
        this.role = role;
    }

    public static User customer(String campusId, String name, String email, String passwordHash,
                                CustomerType customerType) {
        return create(campusId, name, email, passwordHash, Role.CUSTOMER, customerType, null);
    }

    /** Any role; used by the admin (FR-31). */
    public static User create(String campusId, String name, String email, String passwordHash, Role role,
                              CustomerType customerType, Long restaurantId) {
        User user = new User(campusId, name, email, passwordHash, role);
        user.assignRole(role, customerType, restaurantId);
        return user;
    }

    /** Keeps only the details that belong to the role: customer type for customers, restaurant for staff. */
    public void assignRole(Role role, CustomerType customerType, Long restaurantId) {
        this.role = role;
        this.customerType = role == Role.CUSTOMER ? customerType : null;
        this.restaurantId = role == Role.RESTAURANT_STAFF ? restaurantId : null;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public void changePasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public void updateProfile(String name, String email) {
        this.name = name;
        this.email = email;
    }

    public Long getId() {
        return id;
    }

    public String getCampusId() {
        return campusId;
    }

    public String getName() {
        return name;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public Role getRole() {
        return role;
    }

    public CustomerType getCustomerType() {
        return customerType;
    }

    public Long getRestaurantId() {
        return restaurantId;
    }

    public boolean isActive() {
        return active;
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public void markAsDeleted() {
        this.deletedAt = java.time.Instant.now();
        this.active = false;
    }
}
