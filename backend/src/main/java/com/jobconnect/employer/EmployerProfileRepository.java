package com.jobconnect.employer;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface EmployerProfileRepository extends JpaRepository<EmployerProfile, UUID> {
    java.util.Optional<EmployerProfile> findByUser_Id(java.util.UUID userId);
}
