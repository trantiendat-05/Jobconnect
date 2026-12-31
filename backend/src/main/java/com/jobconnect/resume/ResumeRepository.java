package com.jobconnect.resume;

import org.springframework.data.jpa.repository.JpaRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;
import java.util.List;

import java.util.UUID;

public interface ResumeRepository extends JpaRepository<Resume, UUID> {
 org.springframework.data.domain.Page<Resume> findByCandidate_Id(java.util.UUID id, org.springframework.data.domain.Pageable pageable);

    boolean existsByStorageKey(String storageKey);
    List<Resume> findByCandidate_IdOrderByCreatedAtDesc(UUID candidateId);
    Optional<Resume> findByIdAndCandidate_Id(UUID id, UUID candidateId);
    long countByCandidate_Id(UUID candidateId);
    List<Resume> findByCandidate_Id(UUID candidateId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Resume r where r.id = :id")
    Optional<Resume> findByIdForUpdate(@Param("id") UUID id);
}
