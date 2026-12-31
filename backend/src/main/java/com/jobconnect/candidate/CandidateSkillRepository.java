package com.jobconnect.candidate;

import com.jobconnect.candidate.CandidateSkill.CandidateSkillId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CandidateSkillRepository extends JpaRepository<CandidateSkill, CandidateSkillId> {
    java.util.List<CandidateSkill> findByCandidate_Id(java.util.UUID candidateId);

    @org.springframework.data.jpa.repository.Query("select cs from CandidateSkill cs join fetch cs.skill where cs.candidate.id = :candidateId")
    java.util.List<CandidateSkill> findWithSkillByCandidateId(@org.springframework.data.repository.query.Param("candidateId") java.util.UUID candidateId);
}
