package com.jobconnect.candidate.service;

import com.jobconnect.candidate.*;
import com.jobconnect.common.service.DomainException;
import com.jobconnect.skill.Skill;
import com.jobconnect.skill.SkillRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.*;

@Service
public class CandidateService {
    private final CandidateProfileRepository profiles; private final CandidateSkillRepository candidateSkills; private final SkillRepository skills;
    public CandidateService(CandidateProfileRepository profiles, CandidateSkillRepository candidateSkills, SkillRepository skills) { this.profiles = profiles; this.candidateSkills = candidateSkills; this.skills = skills; }
    @Transactional(readOnly = true) public CandidateProfile getProfile(UUID userId) { return profile(userId); }
    @Transactional public CandidateProfile updateProfile(UUID userId, String fullName, String phone, String headline, String bio, String location) {
        CandidateProfile p = profile(userId); if (fullName == null || fullName.isBlank()) throw new DomainException(400, "Họ tên không hợp lệ");
        p.setFullName(fullName); p.setPhone(phone); p.setHeadline(headline); p.setBio(bio); p.setLocation(location); p.setUpdatedAt(Instant.now()); return p;
    }
    @Transactional(readOnly = true) public List<CandidateSkill> listSkills(UUID userId) { return candidateSkills.findWithSkillByCandidateId(profile(userId).getId()); }
    @Transactional public List<CandidateSkill> replaceSkills(UUID userId, Map<UUID, String> skillProficiency) {
        CandidateProfile p = profile(userId); Set<UUID> ids = skillProficiency.keySet();
        List<Skill> found = ids.isEmpty() ? List.of() : skills.findByIdInAndActiveTrue(ids);
        if (found.size() != ids.size()) throw new DomainException(400, "Có kỹ năng không tồn tại hoặc không hoạt động");
        candidateSkills.deleteAllInBatch(candidateSkills.findByCandidate_Id(p.getId()));
        List<CandidateSkill> result = new ArrayList<>(); Instant now = Instant.now();
        for (Skill skill : found) { CandidateSkill cs = new CandidateSkill(); cs.setCandidate(p); cs.setSkill(skill); cs.setId(new CandidateSkill.CandidateSkillId(p.getId(), skill.getId())); cs.setProficiency(skillProficiency.get(skill.getId())); cs.setCreatedAt(now); result.add(candidateSkills.save(cs)); }
        return result;
    }
    private CandidateProfile profile(UUID userId) { return profiles.findByUser_Id(userId).orElseThrow(() -> new DomainException(404, "Hồ sơ Candidate không tồn tại")); }
}
