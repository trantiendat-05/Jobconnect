package com.jobconnect.job;

import com.jobconnect.job.JobSkill.JobSkillId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JobSkillRepository extends JpaRepository<JobSkill, JobSkillId> {
    java.util.List<JobSkill> findByJob_Id(java.util.UUID jobId);
}
