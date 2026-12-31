package com.jobconnect.job.service;

import com.jobconnect.category.*;
import com.jobconnect.common.service.DomainException;
import com.jobconnect.company.*;
import com.jobconnect.job.*;
import com.jobconnect.skill.*;
import com.jobconnect.user.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

@Service
public class JobService {
    private com.jobconnect.ai.JobiIndexHooks aiIndex;
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    public void configureJobiIndex(com.jobconnect.ai.JobiIndexHooks hooks){this.aiIndex=hooks;}
    private final JobRepository jobs; private final CompanyRepository companies; private final UserRepository users;
    private final CategoryRepository categories; private final SkillRepository skills; private final JobSkillRepository jobSkills;
    public JobService(JobRepository jobs, CompanyRepository companies, UserRepository users, CategoryRepository categories, SkillRepository skills, JobSkillRepository jobSkills) {
        this.jobs = jobs; this.companies = companies; this.users = users; this.categories = categories; this.skills = skills; this.jobSkills = jobSkills;
    }
    @Transactional(readOnly = true)
    public Page<Job> search(String q, UUID categoryId, String location, String employmentType, String workplaceType, BigDecimal salaryMin, BigDecimal salaryMax, List<UUID> skillIds, Pageable pageable) {
        return jobs.findAll((root,query,cb)->{
            var predicates=new ArrayList<jakarta.persistence.criteria.Predicate>();
            predicates.add(cb.equal(root.get("status"),"OPEN"));predicates.add(cb.greaterThan(root.get("expiresAt"),Instant.now()));
            if(categoryId!=null)predicates.add(cb.equal(root.get("category").get("id"),categoryId));
            if(blankToNull(location)!=null)predicates.add(cb.like(cb.lower(root.get("location")),"%"+location.trim().toLowerCase(Locale.ROOT)+"%"));
            if(blankToNull(employmentType)!=null)predicates.add(cb.equal(root.get("employmentType"),employmentType.trim()));
            if(blankToNull(workplaceType)!=null)predicates.add(cb.equal(root.get("workplaceType"),workplaceType.trim()));
            if(salaryMin!=null)predicates.add(cb.or(cb.isNull(root.get("salaryMax")),cb.ge(root.get("salaryMax"),salaryMin)));
            if(salaryMax!=null)predicates.add(cb.or(cb.isNull(root.get("salaryMin")),cb.le(root.get("salaryMin"),salaryMax)));
            if(blankToNull(q)!=null){String pattern="%"+q.trim().toLowerCase(Locale.ROOT)+"%";predicates.add(cb.or(cb.like(cb.lower(root.get("title")),pattern),cb.like(cb.lower(root.get("description")),pattern)));}
            if(skillIds!=null&&!skillIds.isEmpty()){var sub=query.subquery(UUID.class);var link=sub.from(JobSkill.class);sub.select(link.get("skill").get("id")).where(cb.equal(link.get("job"),root),link.get("skill").get("id").in(skillIds));predicates.add(cb.exists(sub));}
            return cb.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        },pageable);
    }
    @Transactional(readOnly = true)
    public Job getPublic(UUID id) { Job j = jobs.findWithDetailsById(id).orElseThrow(() -> new DomainException(404, "Job không tồn tại")); if (!isPublic(j, Instant.now())) throw new DomainException(404, "Job không tồn tại"); return j; }
    @Transactional(readOnly = true) public List<Job> listCompanyJobs(UUID companyId) { return jobs.findByCompany_IdOrderByPublishedAtDesc(companyId).stream().filter(j -> isPublic(j, Instant.now())).toList(); }
    @Transactional(readOnly = true) public List<Job> listMine(UUID employerId) { requireEmployer(employerId); Company c = companies.findByOwner_Id(employerId).orElseThrow(() -> new DomainException(409, "Employer chưa có Company")); return jobs.findByCompany_IdOrderByPublishedAtDesc(c.getId()); }
    @Transactional(readOnly = true) public Page<Job> listMine(UUID employerId, Pageable pageable) { requireEmployer(employerId); Company c = companies.findByOwner_Id(employerId).orElseThrow(() -> new DomainException(409, "Employer chưa có Company")); return jobs.findByCompany_IdOrderByPublishedAtDesc(c.getId(), pageable); }
    @Transactional(readOnly = true) public Page<Job> listCompanyJobs(UUID companyId, Pageable pageable) {
        if (!companies.existsById(companyId)) throw new DomainException(404, "Company không tồn tại");
        return jobs.findPublicByCompanyId(companyId, Instant.now(), pageable);
    }
    @Transactional(readOnly = true) public Job getMine(UUID employerId, UUID jobId) { return ownedJob(employerId, jobId); }
    @Transactional(readOnly = true) public Page<Job> listAll(UUID adminUserId, Pageable pageable) { requireAdmin(adminUserId); return jobs.findAll(pageable); }

    @Transactional
    public Job create(UUID employerId, UUID categoryId, String title, String description, String requirements, String benefits,
                      String employmentType, String workplaceType, String location, BigDecimal salaryMin, BigDecimal salaryMax,
                      String currency, Instant expiresAt, Collection<UUID> skillIds) {
        User creator = requireEmployer(employerId); Company company = companies.findByOwner_Id(employerId).orElseThrow(() -> new DomainException(409, "Employer chưa có Company"));
        Category category = categories.findById(categoryId).filter(c -> Boolean.TRUE.equals(c.getActive())).orElseThrow(() -> new DomainException(400, "Category không tồn tại hoặc không hoạt động"));
        validateJob(title, description, employmentType, workplaceType, expiresAt, salaryMin, salaryMax);
        List<Skill> selectedSkills = activeSkills(skillIds);
        Instant now = Instant.now(); Job job = new Job(); job.setCompany(company); job.setCreatedBy(creator); job.setCategory(category); job.setTitle(title); job.setDescription(description); job.setRequirements(requirements); job.setBenefits(benefits);
        job.setEmploymentType(employmentType); job.setWorkplaceType(workplaceType); job.setLocation(location); job.setSalaryMin(salaryMin); job.setSalaryMax(salaryMax); job.setCurrency(currency);
        job.setStatus("OPEN"); job.setPublishedAt(now); job.setExpiresAt(expiresAt); job.setCreatedAt(now); job.setUpdatedAt(now); jobs.save(job);
        if (selectedSkills != null) replaceJobSkills(job, selectedSkills); if(aiIndex!=null)aiIndex.job(job.getId()); return job;
    }

    @Transactional
    public Job update(UUID employerId, UUID jobId, UUID categoryId, String title, String description, String requirements, String benefits,
                      String employmentType, String workplaceType, String location, BigDecimal salaryMin, BigDecimal salaryMax,
                      String currency, Instant expiresAt, Collection<UUID> skillIds) {
        Job job = lockOwnedJob(employerId, jobId); if (!"OPEN".equals(job.getStatus())) throw new DomainException(409, "Chỉ Job OPEN được chỉnh sửa");
        Category category = categories.findById(categoryId).filter(c -> Boolean.TRUE.equals(c.getActive())).orElseThrow(() -> new DomainException(400, "Category không tồn tại hoặc không hoạt động"));
        validateJob(title, description, employmentType, workplaceType, expiresAt, salaryMin, salaryMax);
        List<Skill> selectedSkills = skillIds == null ? null : activeSkills(skillIds); job.setCategory(category); job.setTitle(title); job.setDescription(description); job.setRequirements(requirements); job.setBenefits(benefits);
        job.setEmploymentType(employmentType); job.setWorkplaceType(workplaceType); job.setLocation(location); job.setSalaryMin(salaryMin); job.setSalaryMax(salaryMax); job.setCurrency(currency); job.setExpiresAt(expiresAt); job.setUpdatedAt(Instant.now());
        if (selectedSkills != null) replaceJobSkills(job, selectedSkills); if(aiIndex!=null)aiIndex.job(job.getId()); return job;
    }

    @Transactional public Job close(UUID employerId, UUID jobId) { Job job = lockOwnedJob(employerId, jobId); if (!"OPEN".equals(job.getStatus())) throw new DomainException(409, "Chỉ Job OPEN được đóng"); job.setStatus("CLOSED"); job.setUpdatedAt(Instant.now()); if(aiIndex!=null)aiIndex.job(jobId); return job; }
    @Transactional public Job hide(UUID adminUserId, UUID jobId) { requireAdmin(adminUserId); Job job = jobs.findByIdForUpdate(jobId).orElseThrow(() -> new DomainException(404, "Job không tồn tại")); if (!"OPEN".equals(job.getStatus())) throw new DomainException(409, "Chỉ Job OPEN được ẩn"); job.setStatus("HIDDEN"); job.setUpdatedAt(Instant.now()); if(aiIndex!=null)aiIndex.job(jobId); return job; }

    private Job lockOwnedJob(UUID employerId, UUID jobId) { requireEmployer(employerId); Job job = jobs.findByIdForUpdate(jobId).orElseThrow(() -> new DomainException(404, "Job không tồn tại")); if (!job.getCompany().getOwner().getId().equals(employerId)) throw new DomainException(404, "Job không tồn tại"); return job; }
    private Job ownedJob(UUID employerId, UUID jobId) { requireEmployer(employerId); return jobs.findByIdAndCompany_Owner_Id(jobId, employerId).orElseThrow(() -> new DomainException(404, "Job không tồn tại")); }
    private User requireEmployer(UUID id) { User u = users.findById(id).orElseThrow(() -> new DomainException(404, "Tài khoản không tồn tại")); if (!"EMPLOYER".equals(u.getRole().getCode())) throw new DomainException(403, "Chỉ Employer được phép"); return u; }
    private void requireAdmin(UUID id) { User u = users.findById(id).orElseThrow(() -> new DomainException(404, "Tài khoản không tồn tại")); if (!"ADMIN".equals(u.getRole().getCode())) throw new DomainException(403, "Chỉ Admin được phép"); }
    private List<Skill> activeSkills(Collection<UUID> ids) { if (ids == null || ids.isEmpty()) return List.of(); List<Skill> result = skills.findByIdInAndActiveTrue(new HashSet<>(ids)); if (result.size() != new HashSet<>(ids).size()) throw new DomainException(400, "Có Skill không tồn tại hoặc không hoạt động"); return result; }
    private void replaceJobSkills(Job job, List<Skill> selected) { jobSkills.deleteAllInBatch(jobSkills.findByJob_Id(job.getId())); for (Skill s : selected) { JobSkill js = new JobSkill(); js.setJob(job); js.setSkill(s); js.setId(new JobSkill.JobSkillId(job.getId(), s.getId())); jobSkills.save(js); } }
    private static boolean isPublic(Job j, Instant now) { return "OPEN".equals(j.getStatus()) && j.getExpiresAt().isAfter(now); }
    private static String blankToNull(String v) { return v == null || v.isBlank() ? null : v.trim(); }
    private static void validateJob(String title, String description, String employment, String workplace, Instant expiresAt, BigDecimal min, BigDecimal max) {
        if (title == null || title.isBlank() || title.length() > 200 || description == null || description.isBlank() || employment == null || employment.isBlank() || employment.length() > 30 || workplace == null || workplace.isBlank() || workplace.length() > 30 || expiresAt == null || !expiresAt.isAfter(Instant.now())) throw new DomainException(400, "Thông tin Job không hợp lệ");
        if (min != null && min.signum() < 0 || max != null && max.signum() < 0 || min != null && max != null && min.compareTo(max) > 0) throw new DomainException(400, "Khoảng lương không hợp lệ");
    }
}
