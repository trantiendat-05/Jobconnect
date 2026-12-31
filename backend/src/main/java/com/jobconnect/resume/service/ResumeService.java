package com.jobconnect.resume.service;

import com.jobconnect.application.ApplicationRepository;
import com.jobconnect.candidate.*;
import com.jobconnect.common.service.DomainException;
import com.jobconnect.resume.*;
import com.jobconnect.user.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class ResumeService {
    private final ResumeRepository resumes; private final CandidateProfileRepository candidates; private final ApplicationRepository applications; private final UserRepository users;
    public ResumeService(ResumeRepository resumes, CandidateProfileRepository candidates, ApplicationRepository applications, UserRepository users) { this.resumes = resumes; this.candidates = candidates; this.applications = applications; this.users = users; }

    @Transactional(readOnly=true) public org.springframework.data.domain.Page<Resume> page(java.util.UUID userId,org.springframework.data.domain.Pageable p) { return resumes.findByCandidate_Id(candidate(userId).getId(),p); }
    @Transactional(readOnly = true) public List<Resume> list(UUID userId) { return resumes.findByCandidate_IdOrderByCreatedAtDesc(candidate(userId).getId()); }
    /** Registers metadata for an object already uploaded by the separately configured storage integration. */
    @Transactional(timeout=60) public Resume registerUploadedObject(UUID userId, String title, String storageKey, String filename, String contentType, Long size) {
        CandidateProfile c = candidate(userId); candidates.findByIdForUpdate(c.getId()).orElseThrow(() -> new DomainException(404, "Hồ sơ Candidate không tồn tại")); if (blank(title) || blank(storageKey) || blank(filename) || blank(contentType) || size == null || size <= 0) throw new DomainException(400, "Metadata CV không hợp lệ");
        Resume r = new Resume(); r.setCandidate(c); r.setTitle(title); r.setStorageKey(storageKey); r.setOriginalFilename(filename); r.setContentType(contentType); r.setFileSizeBytes(size); r.setDefaultResume(resumes.countByCandidate_Id(c.getId()) == 0); r.setCreatedAt(Instant.now()); r.setUpdatedAt(r.getCreatedAt()); return resumes.save(r);
    }
    @Transactional public Resume updateMetadata(UUID userId, UUID resumeId, String title) { CandidateProfile c = candidate(userId); Resume r = ownedLocked(resumeId, c.getId()); if (blank(title)) throw new DomainException(400, "Tiêu đề CV không hợp lệ"); r.setTitle(title); r.setUpdatedAt(Instant.now()); return r; }
    @Transactional public Resume setDefault(UUID userId, UUID resumeId) {
        CandidateProfile c = candidate(userId); candidates.findByIdForUpdate(c.getId()).orElseThrow(() -> new DomainException(404, "Hồ sơ Candidate không tồn tại"));
        Resume target = ownedLocked(resumeId, c.getId()); if (Boolean.TRUE.equals(target.getDefaultResume())) return target;
        List<Resume> all = resumes.findByCandidate_Id(c.getId()); Instant now = Instant.now();
        for (Resume r : all) if (Boolean.TRUE.equals(r.getDefaultResume())) { r.setDefaultResume(false); r.setUpdatedAt(now); }
        resumes.flush(); target.setDefaultResume(true); target.setUpdatedAt(now); return target;
    }
    @Transactional(readOnly = true) public Resume getOwned(UUID userId, UUID resumeId) { CandidateProfile c = candidate(userId); return resumes.findByIdAndCandidate_Id(resumeId, c.getId()).orElseThrow(() -> new DomainException(404, "CV không tồn tại")); }
    /** Fails closed until a durable storage deletion/reconciliation integration is configured. */
    @Transactional public String delete(UUID userId, UUID resumeId) {
        CandidateProfile c = candidate(userId); candidates.findByIdForUpdate(c.getId()).orElseThrow(() -> new DomainException(404, "Hồ sơ Candidate không tồn tại"));
        Resume r = ownedLocked(resumeId, c.getId());
        if (applications.existsByResume_Id(resumeId)) throw new DomainException(409, "CV đang được Application sử dụng");
        if (Boolean.TRUE.equals(r.getDefaultResume()) && resumes.countByCandidate_Id(c.getId()) > 1) throw new DomainException(409, "Hãy đặt CV khác làm mặc định trước khi xóa");
        String key = r.getStorageKey(); resumes.delete(r); resumes.flush(); return key;
    }
    private Resume ownedLocked(UUID resumeId, UUID candidateId) { Resume r = resumes.findByIdForUpdate(resumeId).orElseThrow(() -> new DomainException(404, "CV không tồn tại")); if (!r.getCandidate().getId().equals(candidateId)) throw new DomainException(404, "CV không tồn tại"); return r; }
    private CandidateProfile candidate(UUID userId) { User u = users.findById(userId).orElseThrow(() -> new DomainException(404, "Tài khoản không tồn tại")); if (!"CANDIDATE".equals(u.getRole().getCode())) throw new DomainException(403, "Chỉ Candidate được phép"); return candidates.findByUser_Id(userId).orElseThrow(() -> new DomainException(404, "Hồ sơ Candidate không tồn tại")); }
    private static boolean blank(String v) { return v == null || v.isBlank(); }
}