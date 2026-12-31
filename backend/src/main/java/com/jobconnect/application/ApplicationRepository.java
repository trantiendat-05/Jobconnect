package com.jobconnect.application;

import org.springframework.data.jpa.repository.JpaRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

import java.util.UUID;

public interface ApplicationRepository extends JpaRepository<Application, UUID> {
    org.springframework.data.domain.Page<Application> findByJob_Id(UUID jobId, org.springframework.data.domain.Pageable pageable);
 org.springframework.data.domain.Page<Application> findByCandidate_Id(java.util.UUID id, org.springframework.data.domain.Pageable pageable);

    boolean existsByResume_Id(UUID resumeId);
    boolean existsByCandidate_IdAndJob_Id(UUID candidateId, UUID jobId);
    List<Application> findByCandidate_IdOrderByAppliedAtDesc(UUID candidateId);
    List<Application> findByJob_IdOrderByAppliedAtDesc(UUID jobId);
    Optional<Application> findByIdAndCandidate_Id(UUID id, UUID candidateId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Application a where a.id = :id")
    Optional<Application> findByIdForUpdate(@Param("id") UUID id);
}
