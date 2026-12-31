package com.jobconnect.candidate;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface CandidateProfileRepository extends JpaRepository<CandidateProfile, UUID> {
    java.util.Optional<CandidateProfile> findByUser_Id(java.util.UUID userId);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select c from CandidateProfile c where c.id = :id")
    java.util.Optional<CandidateProfile> findByIdForUpdate(@org.springframework.data.repository.query.Param("id") java.util.UUID id);
}
