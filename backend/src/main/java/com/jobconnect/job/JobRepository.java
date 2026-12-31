package com.jobconnect.job;

import org.springframework.data.jpa.repository.JpaRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import java.util.UUID;

public interface JobRepository extends JpaRepository<Job, UUID>, org.springframework.data.jpa.repository.JpaSpecificationExecutor<Job> {
    @Override
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths={"company","category"})
    org.springframework.data.domain.Page<Job> findAll(org.springframework.data.jpa.domain.Specification<Job> specification, org.springframework.data.domain.Pageable pageable);
    @Override
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"company", "category"})
    org.springframework.data.domain.Page<Job> findAll(org.springframework.data.domain.Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select j from Job j where j.id = :id")
    Optional<Job> findByIdForUpdate(@Param("id") UUID id);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"company", "category"})
    Optional<Job> findByIdAndCompany_Owner_Id(UUID id, UUID ownerId);
    List<Job> findByCompany_IdOrderByPublishedAtDesc(UUID companyId);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"company", "category"})
    org.springframework.data.domain.Page<Job> findByCompany_IdOrderByPublishedAtDesc(UUID companyId,
            org.springframework.data.domain.Pageable pageable);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"company", "category"})
    @Query("select j from Job j where j.company.id = :companyId and j.status = 'OPEN' and j.expiresAt > :now")
    org.springframework.data.domain.Page<Job> findPublicByCompanyId(@Param("companyId") UUID companyId,
            @Param("now") Instant now, org.springframework.data.domain.Pageable pageable);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"company", "category"})
    @Query("select j from Job j where j.id = :id")
    Optional<Job> findWithDetailsById(@Param("id") UUID id);

}
