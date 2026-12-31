package com.jobconnect.company;

import com.jobconnect.job.Job;
import com.jobconnect.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(
        name = "companies",
        uniqueConstraints = @UniqueConstraint(name = "uk_companies_owner_id", columnNames = "owner_id")
)
@Getter
@Setter
@NoArgsConstructor
public class Company {

    @Id
    @Column(name = "id", nullable = false, columnDefinition = "uuid")
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false)
    private User owner;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "description", columnDefinition = "text")
    private String description;

    @Column(name = "website", length = 2048)
    private String website;

    @Column(name = "industry", length = 150)
    private String industry;

    @Column(name = "size", length = 50)
    private String size;

    @Column(name = "address", length = 300)
    private String address;

    @Column(name = "logo_url", length = 2048)
    private String logoUrl;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @OneToMany(mappedBy = "company", fetch = FetchType.LAZY)
    private Set<Job> jobs = new HashSet<>();

    @PrePersist
    private void initializeApplicationGeneratedId() {
        if (id == null) {
            id = UUID.randomUUID();
        }
    }
}
