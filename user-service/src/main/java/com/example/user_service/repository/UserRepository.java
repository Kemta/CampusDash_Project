package com.example.user_service.repository;

import com.example.campusdashcommon.Role;
import com.example.user_service.model.User;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByCampusId(String campusId);

    boolean existsByCampusId(String campusId);

    boolean existsByEmail(String email);

    boolean existsByEmailAndIdNot(String email, Long id);

    boolean existsByRoleAndActiveTrue(Role role);

    List<User> findAllByDeletedAtIsNullOrderByIdAsc();

    List<User> findByRoleAndDeletedAtIsNullOrderByIdAsc(Role role);
}
