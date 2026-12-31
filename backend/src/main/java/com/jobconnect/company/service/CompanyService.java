package com.jobconnect.company.service;

import com.jobconnect.common.service.DomainException;
import com.jobconnect.company.*;
import com.jobconnect.user.User;
import com.jobconnect.user.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

@Service
public class CompanyService {
    private com.jobconnect.ai.JobiIndexHooks aiIndex;
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    public void configureJobiIndex(com.jobconnect.ai.JobiIndexHooks hooks){this.aiIndex=hooks;}
    private final CompanyRepository companies; private final UserRepository users;
    public CompanyService(CompanyRepository companies, UserRepository users) { this.companies = companies; this.users = users; }
    @Transactional public Company create(UUID authenticatedUserId, String name, String description, String website, String industry, String size, String address, String logoUrl) {
        User owner = employer(authenticatedUserId); if (companies.findByOwner_Id(owner.getId()).isPresent()) throw new DomainException(409, "Employer đã có Company");
        if (name == null || name.isBlank()) throw new DomainException(400, "Tên Company không hợp lệ");
        Company c = new Company(); c.setOwner(owner); c.setName(name); c.setDescription(description); c.setWebsite(website); c.setIndustry(industry); c.setSize(size); c.setAddress(address); c.setLogoUrl(logoUrl); c.setCreatedAt(Instant.now()); c.setUpdatedAt(c.getCreatedAt()); try { return companies.saveAndFlush(c); } catch (org.springframework.dao.DataIntegrityViolationException e) { throw new DomainException(409, "Employer đã có Company"); }
    }
    @Transactional(readOnly = true) public Company getMine(UUID authenticatedUserId) { employer(authenticatedUserId); return companies.findByOwner_Id(authenticatedUserId).orElseThrow(() -> new DomainException(404, "Company không tồn tại")); }
    @Transactional(readOnly = true) public Company getPublic(UUID companyId) { return companies.findById(companyId).orElseThrow(() -> new DomainException(404, "Company không tồn tại")); }
    @Transactional(readOnly = true) public Page<Company> listAll(UUID adminUserId, Pageable pageable) { requireAdmin(adminUserId); return companies.findAll(pageable); }
    @Transactional public Company updateMine(UUID authenticatedUserId, String name, String description, String website, String industry, String size, String address, String logoUrl) {
        Company c = getMine(authenticatedUserId); if (name == null || name.isBlank()) throw new DomainException(400, "Tên Company không hợp lệ");
        c.setName(name); c.setDescription(description); c.setWebsite(website); c.setIndustry(industry); c.setSize(size); c.setAddress(address); c.setLogoUrl(logoUrl); c.setUpdatedAt(Instant.now()); if(aiIndex!=null)aiIndex.company(c.getId()); return c;
    }
    public Company requireOwned(UUID ownerId, UUID companyId) { return companies.findByIdAndOwner_Id(companyId, ownerId).orElseThrow(() -> new DomainException(404, "Company không tồn tại")); }
    private User employer(UUID userId) { User u = users.findById(userId).orElseThrow(() -> new DomainException(404, "Tài khoản không tồn tại")); if (!"EMPLOYER".equals(u.getRole().getCode())) throw new DomainException(403, "Chỉ Employer được phép"); return u; }
    private void requireAdmin(UUID userId) { User u = users.findById(userId).orElseThrow(() -> new DomainException(404, "Tài khoản không tồn tại")); if (!"ADMIN".equals(u.getRole().getCode())) throw new DomainException(403, "Chỉ Admin được phép"); }
}
