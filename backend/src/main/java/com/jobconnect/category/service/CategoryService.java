package com.jobconnect.category.service;

import com.jobconnect.category.*;
import com.jobconnect.common.service.DomainException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import com.jobconnect.user.User;
import com.jobconnect.user.UserRepository;

@Service
public class CategoryService {
    private com.jobconnect.ai.JobiIndexHooks aiIndex;
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    public void configureJobiIndex(com.jobconnect.ai.JobiIndexHooks hooks){this.aiIndex=hooks;}
    private final CategoryRepository categories; private final UserRepository users;
    public CategoryService(CategoryRepository categories, UserRepository users) { this.categories = categories; this.users = users; }
    @Transactional(readOnly = true) public List<Category> listActive() { return categories.findByActiveTrueOrderByNameAsc(); }
    @Transactional public Category create(UUID adminUserId, String name, String description) { requireAdmin(adminUserId); if (name == null || name.isBlank()) throw new DomainException(400, "Tên category không hợp lệ"); if (categories.findByNameIgnoreCase(name.trim()).isPresent()) throw new DomainException(409, "Category đã tồn tại"); Category c = new Category(); c.setName(name.trim()); c.setDescription(description); c.setActive(true); c.setCreatedAt(Instant.now()); c.setUpdatedAt(c.getCreatedAt()); try { return categories.saveAndFlush(c); } catch (org.springframework.dao.DataIntegrityViolationException e) { throw new DomainException(409, "Category đã tồn tại"); } }
    @Transactional public Category update(UUID adminUserId, UUID id, String name, String description, Boolean active) { requireAdmin(adminUserId); Category c = categories.findById(id).orElseThrow(() -> new DomainException(404, "Category không tồn tại")); if (name != null && !name.isBlank()) c.setName(name.trim()); if (description != null) c.setDescription(description); if (active != null) c.setActive(active); c.setUpdatedAt(Instant.now()); try { Category saved=categories.saveAndFlush(c); if(aiIndex!=null)aiIndex.category(id); return saved; } catch (org.springframework.dao.DataIntegrityViolationException e) { throw new DomainException(409, "Category đã tồn tại hoặc đang được tham chiếu"); } }
    private void requireAdmin(UUID id) { User u = users.findById(id).orElseThrow(() -> new DomainException(404, "Tài khoản không tồn tại")); if (!"ADMIN".equals(u.getRole().getCode())) throw new DomainException(403, "Chỉ Admin được phép"); }
}
