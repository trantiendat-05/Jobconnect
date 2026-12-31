package com.jobconnect.job;

import com.jobconnect.category.Category;
import com.jobconnect.company.Company;
import com.jobconnect.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Check;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(
        name = "jobs",
        indexes = {
                @Index(name = "idx_jobs_created_by", columnList = "created_by"),
                @Index(name = "idx_jobs_status_expires_published", columnList = "status, expires_at, published_at DESC"),
                @Index(name = "idx_jobs_category_status_published", columnList = "category_id, status, published_at DESC"),
                @Index(name = "idx_jobs_company_status_published", columnList = "company_id, status, published_at DESC")
        }
)
@Check(constraints = "status IN ('OPEN', 'CLOSED', 'HIDDEN') "
        + "AND (salary_min IS NULL OR salary_min >= 0) "
        + "AND (salary_max IS NULL OR salary_max >= 0) "
        + "AND (salary_min IS NULL OR salary_max IS NULL OR salary_min <= salary_max)")
@Getter
@Setter
@NoArgsConstructor
public class Job {

    @Id
    @Column(name = "id", nullable = false, columnDefinition = "uuid")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by", nullable = false)
    private User createdBy;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "description", nullable = false, columnDefinition = "text")
    private String description;

    @Column(name = "requirements", columnDefinition = "text")
    private String requirements;

    @Column(name = "benefits", columnDefinition = "text")
    private String benefits;

    // Database Design lists examples but does not finalize the allowed values.
    @Column(name = "employment_type", nullable = false, length = 30)
    private String employmentType;

    // Database Design lists examples but does not finalize the allowed values.
    @Column(name = "workplace_type", nullable = false, length = 30)
    private String workplaceType;

    @Column(name = "location", length = 200)
    private String location;

    @Column(name = "salary_min", precision = 14, scale = 2)
    private BigDecimal salaryMin;

    @Column(name = "salary_max", precision = 14, scale = 2)
    private BigDecimal salaryMax;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency", columnDefinition = "char(3)")
    private String currency;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "published_at", nullable = false)
    private Instant publishedAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @OneToMany(mappedBy = "job", fetch = FetchType.LAZY)
    private Set<JobSkill> jobSkills = new HashSet<>();

    @PrePersist
    private void initializeApplicationGeneratedId() {
        if (id == null) {
            id = UUID.randomUUID();
        }
    }
}
