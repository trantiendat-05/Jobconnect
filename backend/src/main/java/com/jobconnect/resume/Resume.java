package com.jobconnect.resume;

import com.jobconnect.candidate.CandidateProfile;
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
        name = "resumes",
        uniqueConstraints = @UniqueConstraint(name = "uk_resumes_storage_key", columnNames = "storage_key"),
        indexes = @Index(name = "idx_resumes_candidate_id", columnList = "candidate_id")
)
@Getter
@Setter
@NoArgsConstructor
public class Resume {

    @Id
    @Column(name = "id", nullable = false, columnDefinition = "uuid")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "candidate_id", nullable = false)
    private CandidateProfile candidate;

    @Column(name = "title", nullable = false, length = 150)
    private String title;

    @Column(name = "storage_key", nullable = false, length = 1024)
    private String storageKey;

    @Column(name = "original_filename", nullable = false, length = 255)
    private String originalFilename;

    @Column(name = "content_type", nullable = false, length = 120)
    private String contentType;

    @Column(name = "file_size_bytes", nullable = false)
    private Long fileSizeBytes;

    @Column(name = "is_default", nullable = false)
    private Boolean defaultResume = false;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    private void initializeApplicationGeneratedValues() {
        if (id == null) {
            id = UUID.randomUUID();
        }
        if (defaultResume == null) {
            defaultResume = false;
        }
    }
}
