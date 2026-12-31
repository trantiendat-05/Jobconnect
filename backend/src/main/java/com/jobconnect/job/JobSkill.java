package com.jobconnect.job;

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
import java.util.UUID;

@Entity
@Table(name = "job_skills")
@Getter
@Setter
@NoArgsConstructor
public class JobSkill {

    @EmbeddedId
    private JobSkillId id;

    @MapsId("jobId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "job_id", nullable = false)
    private Job job;

    @MapsId("skillId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "skill_id", nullable = false)
    private Skill skill;

    @PrePersist
    private void populateCompositeId() {
        if (id == null && job != null && skill != null
                && job.getId() != null && skill.getId() != null) {
            id = new JobSkillId(job.getId(), skill.getId());
        }
    }

    @Embeddable
    @Getter
    @Setter
    @NoArgsConstructor
    @EqualsAndHashCode
    public static class JobSkillId implements Serializable {

        @Column(name = "job_id", nullable = false, columnDefinition = "uuid")
        private UUID jobId;

        @Column(name = "skill_id", nullable = false, columnDefinition = "uuid")
        private UUID skillId;

        public JobSkillId(UUID jobId, UUID skillId) {
            this.jobId = jobId;
            this.skillId = skillId;
        }
    }
}
