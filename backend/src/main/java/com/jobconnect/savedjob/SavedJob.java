package com.jobconnect.savedjob;

import com.jobconnect.candidate.CandidateProfile;
import com.jobconnect.job.Job;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "saved_jobs",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_saved_jobs_candidate_job",
                columnNames = {"candidate_id", "job_id"}
        ),
        indexes = @Index(name = "idx_saved_jobs_candidate_created", columnList = "candidate_id, created_at DESC")
)
@Getter
@Setter
@NoArgsConstructor
public class SavedJob {

    @Id
    @Column(name = "id", nullable = false, columnDefinition = "uuid")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "candidate_id", nullable = false)
    private CandidateProfile candidate;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "job_id", nullable = false)
    private Job job;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @PrePersist
    private void initializeApplicationGeneratedId() {
        if (id == null) {
            id = UUID.randomUUID();
        }
    }
}
