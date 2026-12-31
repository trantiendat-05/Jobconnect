package com.jobconnect.application.service;

import com.jobconnect.application.*;
import com.jobconnect.candidate.*;
import com.jobconnect.common.service.DomainException;
import com.jobconnect.job.*;
import com.jobconnect.resume.*;
import com.jobconnect.user.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

@Service
public class ApplicationService {
    private final ApplicationRepository applications; private final CandidateProfileRepository candidates; private final JobRepository jobs; private final ResumeRepository resumes; private final UserRepository users;
    public ApplicationService(ApplicationRepository applications, CandidateProfileRepository candidates, JobRepository jobs, ResumeRepository resumes, UserRepository users) { this.applications = applications; this.candidates = candidates; this.jobs = jobs; this.resumes = resumes; this.users = users; }

    @Transactional(readOnly=true) public org.springframework.data.domain.Page<Application> page(java.util.UUID userId,org.springframework.data.domain.Pageable p) { return applications.findByCandidate_Id(candidate(userId).getId(),p); }
    @Transactional
    public Application apply(UUID candidateUserId, UUID jobId, UUID resumeId, String coverLetter) {
        CandidateProfile candidate = candidate(candidateUserId);
        Job job = jobs.findByIdForUpdate(jobId).orElseThrow(() -> new DomainException(404, "Job không tồn tại"));
        Instant now = Instant.now(); if (!"OPEN".equals(job.getStatus()) || !job.getExpiresAt().isAfter(now)) throw new DomainException(409, "Job không nhận đơn ứng tuyển");
        Resume resume = resumes.findByIdForUpdate(resumeId).orElseThrow(() -> new DomainException(404, "CV không tồn tại"));
        if (!resume.getCandidate().getId().equals(candidate.getId())) throw new DomainException(403, "CV không thuộc Candidate hiện tại");
        if (applications.existsByCandidate_IdAndJob_Id(candidate.getId(), jobId)) throw new DomainException(409, "Candidate đã ứng tuyển Job này");
        Application app = new Application(); app.setCandidate(candidate); app.setJob(job); app.setResume(resume); app.setCoverLetter(coverLetter); app.setStatus("PENDING"); app.setAppliedAt(now); app.setUpdatedAt(now);
        try { return applications.saveAndFlush(app); } catch (org.springframework.dao.DataIntegrityViolationException e) { throw new DomainException(409, "Candidate đã ứng tuyển Job này"); }
    }
    @Transactional(readOnly = true) public List<Application> listMine(UUID userId) { return applications.findByCandidate_IdOrderByAppliedAtDesc(candidate(userId).getId()); }
    @Transactional(readOnly = true) public Application getMine(UUID userId, UUID applicationId) { return applications.findByIdAndCandidate_Id(applicationId, candidate(userId).getId()).orElseThrow(() -> new DomainException(404, "Application không tồn tại")); }
    @Transactional public Application withdraw(UUID userId, UUID applicationId) {
        CandidateProfile candidate = candidate(userId); Application app = applications.findByIdForUpdate(applicationId).orElseThrow(() -> new DomainException(404, "Application không tồn tại"));
        if (!app.getCandidate().getId().equals(candidate.getId())) throw new DomainException(404, "Application không tồn tại");
        if (!"PENDING".equals(app.getStatus()) && !"REVIEWING".equals(app.getStatus())) throw new DomainException(409, "Application không thể rút ở trạng thái hiện tại");
        app.setStatus("WITHDRAWN"); app.setUpdatedAt(Instant.now()); return app;
    }
    @Transactional(readOnly = true) public List<Application> listForJob(UUID employerId, UUID jobId) { requireEmployer(employerId); Job job = jobs.findByIdAndCompany_Owner_Id(jobId, employerId).orElseThrow(() -> new DomainException(404, "Job không tồn tại")); return applications.findByJob_IdOrderByAppliedAtDesc(job.getId()); }
    @Transactional(readOnly=true) public Page<Application> pageForJob(UUID employerId,UUID jobId,Pageable p){requireEmployer(employerId);Job job=jobs.findByIdAndCompany_Owner_Id(jobId,employerId).orElseThrow(()->new DomainException(404,"Job unavailable"));return applications.findByJob_Id(job.getId(),p);}
    @Transactional(readOnly = true) public Application getForEmployer(UUID employerId, UUID applicationId) { requireEmployer(employerId); Application a = applications.findById(applicationId).orElseThrow(() -> new DomainException(404, "Application không tồn tại")); if (!a.getJob().getCompany().getOwner().getId().equals(employerId)) throw new DomainException(404, "Application không tồn tại"); return a; }
    @Transactional(readOnly = true) public Page<Application> listAll(UUID adminUserId, Pageable pageable) { requireAdmin(adminUserId); return applications.findAll(pageable); }
    @Transactional public Application updateStatus(UUID employerId, UUID applicationId, String target) {
        requireEmployer(employerId); Application app = applications.findByIdForUpdate(applicationId).orElseThrow(() -> new DomainException(404, "Application không tồn tại"));
        if (!app.getJob().getCompany().getOwner().getId().equals(employerId)) throw new DomainException(404, "Application không tồn tại");
        boolean valid = "PENDING".equals(app.getStatus()) && List.of("REVIEWING", "ACCEPTED", "REJECTED").contains(target)
                || "REVIEWING".equals(app.getStatus()) && List.of("ACCEPTED", "REJECTED").contains(target);
        if (!valid) throw new DomainException(409, "Chuyển trạng thái Application không hợp lệ"); app.setStatus(target); app.setUpdatedAt(Instant.now()); return app;
    }
    private CandidateProfile candidate(UUID userId) { User u = users.findById(userId).orElseThrow(() -> new DomainException(404, "Tài khoản không tồn tại")); if (!"CANDIDATE".equals(u.getRole().getCode())) throw new DomainException(403, "Chỉ Candidate được phép"); return candidates.findByUser_Id(userId).orElseThrow(() -> new DomainException(404, "Hồ sơ Candidate không tồn tại")); }
    private void requireEmployer(UUID userId) { User u = users.findById(userId).orElseThrow(() -> new DomainException(404, "Tài khoản không tồn tại")); if (!"EMPLOYER".equals(u.getRole().getCode())) throw new DomainException(403, "Chỉ Employer được phép"); }
    private void requireAdmin(UUID userId) { User u = users.findById(userId).orElseThrow(() -> new DomainException(404, "Tài khoản không tồn tại")); if (!"ADMIN".equals(u.getRole().getCode())) throw new DomainException(403, "Chỉ Admin được phép"); }
}
