package com.jobconnect.admin;

import com.jobconnect.application.service.ApplicationService;
import com.jobconnect.category.Category;
import com.jobconnect.category.service.CategoryService;
import com.jobconnect.common.api.PageResponse;
import com.jobconnect.common.api.Paging;
import com.jobconnect.company.Company;
import com.jobconnect.company.service.CompanyService;
import com.jobconnect.notification.Notification;
import com.jobconnect.notification.service.NotificationService;
import com.jobconnect.security.AuthenticatedUser;
import com.jobconnect.skill.Skill;
import com.jobconnect.skill.service.SkillService;
import com.jobconnect.user.User;
import com.jobconnect.user.service.UserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminController {
    private final UserService users; private final CompanyService companies; private final ApplicationService applications;
    private final NotificationService notifications; private final CategoryService categories; private final SkillService skills;
    public AdminController(UserService users, CompanyService companies, ApplicationService applications, NotificationService notifications, CategoryService categories, SkillService skills) { this.users=users; this.companies=companies; this.applications=applications; this.notifications=notifications; this.categories=categories; this.skills=skills; }

    @GetMapping("/users") public PageResponse<UserResponse> listUsers(@AuthenticationPrincipal AuthenticatedUser actor, @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="20") int size, @RequestParam(required=false) String sort) { Pageable p=Paging.of(page,size,sort,"createdAt,desc",Set.of("createdAt","email","updatedAt")); return PageResponse.from(users.listAccounts(actor.getId(),p),UserResponse::from); }
    @GetMapping("/users/{userId}") public UserResponse getUser(@AuthenticationPrincipal AuthenticatedUser actor,@PathVariable UUID userId) { return UserResponse.from(users.getAccount(actor.getId(),userId)); }
    @PatchMapping("/users/{userId}/status") public UserResponse setStatus(@AuthenticationPrincipal AuthenticatedUser actor,@PathVariable UUID userId,@Valid @RequestBody AccountStatusRequest request) { return UserResponse.from(users.setAccountActive(actor.getId(),userId,request.isActive())); }
    @GetMapping("/companies") public PageResponse<CompanyResponse> listCompanies(@AuthenticationPrincipal AuthenticatedUser actor,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,@RequestParam(required=false) String sort) { return PageResponse.from(companies.listAll(actor.getId(),Paging.of(page,size,sort,"createdAt,desc",Set.of("name","createdAt","updatedAt"))),CompanyResponse::from); }
    @GetMapping("/applications") public PageResponse<ApplicationResponse> listApplications(@AuthenticationPrincipal AuthenticatedUser actor,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,@RequestParam(required=false) String sort) { Page<?> result=applications.listAll(actor.getId(),Paging.of(page,size,sort,"appliedAt,desc",Set.of("appliedAt","updatedAt","status"))); return new PageResponse<>(result.getContent().stream().map(v->{com.jobconnect.application.Application a=(com.jobconnect.application.Application)v; return ApplicationResponse.from(a);}).toList(),result.getNumber(),result.getSize(),result.getTotalElements(),result.getTotalPages()); }
    @GetMapping("/notifications") public PageResponse<NotificationResponse> listNotifications(@AuthenticationPrincipal AuthenticatedUser actor,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,@RequestParam(required=false) String sort) { return PageResponse.from(notifications.listAll(actor.getId(),Paging.of(page,size,sort,"createdAt,desc",Set.of("createdAt","readAt","type"))),NotificationResponse::from); }
    @PostMapping("/categories") public CategoryResponse createCategory(@AuthenticationPrincipal AuthenticatedUser actor,@Valid @RequestBody CatalogRequest request) { return CategoryResponse.from(categories.create(actor.getId(),request.name(),request.description())); }
    @PatchMapping("/categories/{id}") public CategoryResponse updateCategory(@AuthenticationPrincipal AuthenticatedUser actor,@PathVariable UUID id,@Valid @RequestBody CatalogUpdateRequest request) { return CategoryResponse.from(categories.update(actor.getId(),id,request.name(),request.description(),request.active())); }
    @PostMapping("/skills") public SkillResponse createSkill(@AuthenticationPrincipal AuthenticatedUser actor,@Valid @RequestBody CatalogRequest request) { return SkillResponse.from(skills.create(actor.getId(),request.name(),request.description())); }
    @PatchMapping("/skills/{id}") public SkillResponse updateSkill(@AuthenticationPrincipal AuthenticatedUser actor,@PathVariable UUID id,@Valid @RequestBody CatalogUpdateRequest request) { return SkillResponse.from(skills.update(actor.getId(),id,request.name(),request.description(),request.active())); }

    @org.springframework.beans.factory.annotation.Autowired private com.jobconnect.category.CategoryRepository categoryRepository;
    @org.springframework.beans.factory.annotation.Autowired private com.jobconnect.skill.SkillRepository skillRepository;
    @GetMapping("/categories") public PageResponse<CategoryResponse> categoryList(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) { return PageResponse.from(categoryRepository.findAll(Paging.of(page,size,null,"name,asc",Set.of("name"))),CategoryResponse::from); }
    @GetMapping("/skills") public PageResponse<SkillResponse> skillList(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) { return PageResponse.from(skillRepository.findAll(Paging.of(page,size,null,"name,asc",Set.of("name"))),SkillResponse::from); }
    public record AccountStatusRequest(@jakarta.validation.constraints.NotNull Boolean isActive) { }
    public record CatalogRequest(@NotBlank @Size(max=120) String name,String description) { }
    public record CatalogUpdateRequest(@Size(max=120) String name,String description,Boolean active) { }
    public record UserResponse(UUID id,String email,String role,boolean active,Integer tokenVersion,Instant emailVerifiedAt,Instant createdAt,Instant updatedAt) { static UserResponse from(User u){return new UserResponse(u.getId(),u.getEmail(),u.getRole().getCode(),Boolean.TRUE.equals(u.getActive()),u.getTokenVersion(),u.getEmailVerifiedAt(),u.getCreatedAt(),u.getUpdatedAt());} }
    public record CompanyResponse(UUID id,String name,String industry,String size,String address,Instant createdAt) { static CompanyResponse from(Company c){return new CompanyResponse(c.getId(),c.getName(),c.getIndustry(),c.getSize(),c.getAddress(),c.getCreatedAt());} }
    public record ApplicationResponse(UUID id,UUID candidateId,UUID jobId,String status,Instant appliedAt,Instant updatedAt) { static ApplicationResponse from(com.jobconnect.application.Application a){return new ApplicationResponse(a.getId(),a.getCandidate().getId(),a.getJob().getId(),a.getStatus(),a.getAppliedAt(),a.getUpdatedAt());} }
    public record NotificationResponse(UUID id,UUID userId,String type,String title,String body,Instant readAt,Instant createdAt) { static NotificationResponse from(Notification n){return new NotificationResponse(n.getId(),n.getUser().getId(),n.getType(),n.getTitle(),n.getBody(),n.getReadAt(),n.getCreatedAt());} }
    public record CategoryResponse(UUID id,String name,String description,boolean active) { static CategoryResponse from(Category c){return new CategoryResponse(c.getId(),c.getName(),c.getDescription(),Boolean.TRUE.equals(c.getActive()));} }
    public record SkillResponse(UUID id,String name,String description,boolean active) { static SkillResponse from(Skill s){return new SkillResponse(s.getId(),s.getName(),s.getDescription(),Boolean.TRUE.equals(s.getActive()));} }
}
