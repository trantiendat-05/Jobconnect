package com.jobconnect.company;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface CompanyRepository extends JpaRepository<Company, UUID> {
    java.util.Optional<Company> findByOwner_Id(java.util.UUID ownerId);
    java.util.Optional<Company> findByIdAndOwner_Id(java.util.UUID id, java.util.UUID ownerId);
}
