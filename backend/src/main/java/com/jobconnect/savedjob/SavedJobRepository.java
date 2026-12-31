package com.jobconnect.savedjob;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface SavedJobRepository extends JpaRepository<SavedJob, UUID> {
 org.springframework.data.domain.Page<SavedJob> findByCandidate_Id(java.util.UUID id, org.springframework.data.domain.Pageable pageable);

    java.util.Optional<SavedJob> findByCandidate_IdAndJob_Id(java.util.UUID candidateId, java.util.UUID jobId);
    java.util.List<SavedJob> findByCandidate_IdOrderByCreatedAtDesc(java.util.UUID candidateId);
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query(value = "insert into saved_jobs (id, candidate_id, job_id, created_at) values (:id, :candidateId, :jobId, :createdAt) on conflict (candidate_id, job_id) do nothing", nativeQuery = true)
    int insertIfAbsent(@org.springframework.data.repository.query.Param("id") java.util.UUID id,
                       @org.springframework.data.repository.query.Param("candidateId") java.util.UUID candidateId,
                       @org.springframework.data.repository.query.Param("jobId") java.util.UUID jobId,
                       @org.springframework.data.repository.query.Param("createdAt") java.time.Instant createdAt);
}
