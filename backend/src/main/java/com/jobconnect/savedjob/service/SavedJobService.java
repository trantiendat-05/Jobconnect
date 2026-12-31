package com.jobconnect.savedjob.service;

import com.jobconnect.candidate.*;
import com.jobconnect.common.service.DomainException;
import com.jobconnect.job.*;
import com.jobconnect.savedjob.*;
import com.jobconnect.user.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class SavedJobService {
    private final SavedJobRepository saved; private final CandidateProfileRepository candidates; private final JobRepository jobs; private final UserRepository users;
    public SavedJobService(SavedJobRepository saved, CandidateProfileRepository candidates, JobRepository jobs, UserRepository users) { this.saved = saved; this.candidates = candidates; this.jobs = jobs; this.users = users; }
    @Transactional(readOnly=true) public org.springframework.data.domain.Page<SavedJob> page(java.util.UUID userId,org.springframework.data.domain.Pageable p) { return saved.findByCandidate_Id(candidate(userId).getId(),p); }
    @Transactional public SavedJob save(UUID userId, UUID jobId) { CandidateProfile c = candidate(userId); Job j = jobs.findById(jobId).orElseThrow(() -> new DomainException(404, "Job không tồn tại")); saved.insertIfAbsent(UUID.randomUUID(), c.getId(), j.getId(), Instant.now()); return saved.findByCandidate_IdAndJob_Id(c.getId(), jobId).orElseThrow(() -> new DomainException(500, "Không thể lưu Job")); }
    @Transactional public void unsave(UUID userId, UUID jobId) { CandidateProfile c = candidate(userId); saved.findByCandidate_IdAndJob_Id(c.getId(), jobId).ifPresent(saved::delete); }
    @Transactional(readOnly = true) public List<SavedJob> list(UUID userId) { return saved.findByCandidate_IdOrderByCreatedAtDesc(candidate(userId).getId()); }
    private CandidateProfile candidate(UUID userId) { User u = users.findById(userId).orElseThrow(() -> new DomainException(404, "Tài khoản không tồn tại")); if (!"CANDIDATE".equals(u.getRole().getCode())) throw new DomainException(403, "Chỉ Candidate được phép"); return candidates.findByUser_Id(userId).orElseThrow(() -> new DomainException(404, "Hồ sơ Candidate không tồn tại")); }
}
