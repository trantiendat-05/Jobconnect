package com.jobconnect.candidate;

import com.jobconnect.skill.Skill;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "candidate_skills")
@Getter
@Setter
@NoArgsConstructor
public class CandidateSkill {

    @EmbeddedId
    private CandidateSkillId id;

    @MapsId("candidateId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "candidate_id", nullable = false)
    private CandidateProfile candidate;

    @MapsId("skillId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "skill_id", nullable = false)
    private Skill skill;

    @Column(name = "proficiency", length = 30)
    private String proficiency;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @PrePersist
    private void populateCompositeId() {
        if (id == null && candidate != null && skill != null
                && candidate.getId() != null && skill.getId() != null) {
            id = new CandidateSkillId(candidate.getId(), skill.getId());
        }
    }

    @Embeddable
    @Getter
    @Setter
    @NoArgsConstructor
    @EqualsAndHashCode
    public static class CandidateSkillId implements Serializable {

        @Column(name = "candidate_id", nullable = false, columnDefinition = "uuid")
        private UUID candidateId;

        @Column(name = "skill_id", nullable = false, columnDefinition = "uuid")
        private UUID skillId;

        public CandidateSkillId(UUID candidateId, UUID skillId) {
            this.candidateId = candidateId;
            this.skillId = skillId;
        }
    }
}
