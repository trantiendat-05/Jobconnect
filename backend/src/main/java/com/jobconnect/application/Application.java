package com.jobconnect.application;

import com.jobconnect.candidate.CandidateProfile;
import com.jobconnect.job.Job;
import com.jobconnect.resume.Resume;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Check;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "applications",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_applications_candidate_job",
                columnNames = {"candidate_id", "job_id"}
        ),
        indexes = {
                @Index(name = "idx_applications_job_status_applied", columnList = "job_id, status, applied_at DESC"),
                @Index(name = "idx_applications_candidate_applied", columnList = "candidate_id, applied_at DESC"),
                @Index(name = "idx_applications_resume_id", columnList = "resume_id")
        }
)
@Check(constraints = "status IN ('PENDING', 'REVIEWING', 'ACCEPTED', 'REJECTED', 'WITHDRAWN')")
@Getter
@Setter
@NoArgsConstructor
public class Application {

    @jakarta.persistence.Id
    @Column(name = "id", nullable = false, columnDefinition = "uuid")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "candidate_id", nullable = false)
    private CandidateProfile candidate;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "job_id", nullable = false)
    private Job job;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "resume_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_applications_resume_restrict")
    )
    private Resume resume;

    @Column(name = "cover_letter", columnDefinition = "text")
    private String coverLetter;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "applied_at", nullable = false)
    private Instant appliedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    private void initializeApplicationGeneratedId() {
        if (id == null) {
            id = UUID.randomUUID();
        }
    }
}
