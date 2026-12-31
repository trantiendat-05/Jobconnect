package com.jobconnect.skill.service;

import com.jobconnect.common.service.DomainException;
import com.jobconnect.skill.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import com.jobconnect.user.User;
import com.jobconnect.user.UserRepository;

@Service
public class SkillService {
    private com.jobconnect.ai.JobiIndexHooks aiIndex;
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    public void configureJobiIndex(com.jobconnect.ai.JobiIndexHooks hooks){this.aiIndex=hooks;}
    private final SkillRepository skills; private final UserRepository users;
    public SkillService(SkillRepository skills, UserRepository users) { this.skills = skills; this.users = users; }
    @Transactional(readOnly = true) public List<Skill> listActive() { return skills.findByActiveTrueOrderByNameAsc(); }
    @Transactional public Skill create(UUID adminUserId, String name, String description) { requireAdmin(adminUserId); if (name == null || name.isBlank()) throw new DomainException(400, "Tên skill không hợp lệ"); if (skills.findByNameIgnoreCase(name.trim()).isPresent()) throw new DomainException(409, "Skill đã tồn tại"); Skill s = new Skill(); s.setName(name.trim()); s.setDescription(description); s.setActive(true); s.setCreatedAt(Instant.now()); s.setUpdatedAt(s.getCreatedAt()); try { return skills.saveAndFlush(s); } catch (org.springframework.dao.DataIntegrityViolationException e) { throw new DomainException(409, "Skill đã tồn tại"); } }
    @Transactional public Skill update(UUID adminUserId, UUID id, String name, String description, Boolean active) { requireAdmin(adminUserId); Skill s = skills.findById(id).orElseThrow(() -> new DomainException(404, "Skill không tồn tại")); if (name != null && !name.isBlank()) s.setName(name.trim()); if (description != null) s.setDescription(description); if (active != null) s.setActive(active); s.setUpdatedAt(Instant.now()); try { Skill saved=skills.saveAndFlush(s); if(aiIndex!=null)aiIndex.skill(id); return saved; } catch (org.springframework.dao.DataIntegrityViolationException e) { throw new DomainException(409, "Skill đã tồn tại hoặc đang được tham chiếu"); } }
    private void requireAdmin(UUID id) { User u = users.findById(id).orElseThrow(() -> new DomainException(404, "Tài khoản không tồn tại")); if (!"ADMIN".equals(u.getRole().getCode())) throw new DomainException(403, "Chỉ Admin được phép"); }
}
