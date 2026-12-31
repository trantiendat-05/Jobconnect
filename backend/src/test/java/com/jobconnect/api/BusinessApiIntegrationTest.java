package com.jobconnect.api;

import com.jobconnect.candidate.CandidateController;
import com.jobconnect.candidate.CandidateProfile;
import com.jobconnect.candidate.service.CandidateService;
import com.jobconnect.category.Category;
import com.jobconnect.company.Company;
import com.jobconnect.company.CompanyController;
import com.jobconnect.company.service.CompanyService;
import com.jobconnect.employer.EmployerController;
import com.jobconnect.employer.service.EmployerService;
import com.jobconnect.job.Job;
import com.jobconnect.job.JobController;
import com.jobconnect.job.service.JobService;
import com.jobconnect.security.ApiSecurityErrorHandler;
import com.jobconnect.security.JwtAuthenticationFilter;
import com.jobconnect.security.JwtSecurityConfiguration;
import com.jobconnect.security.JwtService;
import com.jobconnect.security.SecurityConfiguration;
import com.jobconnect.user.Role;
import com.jobconnect.user.User;
import com.jobconnect.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({CandidateController.class, EmployerController.class, CompanyController.class, JobController.class})
@Import({SecurityConfiguration.class, JwtSecurityConfiguration.class, JwtService.class,
        JwtAuthenticationFilter.class, ApiSecurityErrorHandler.class})
@TestPropertySource(properties = {
        "jobconnect.jwt.secret-base64=am9iY29ubmVjdC1idXNpbmVzcy1hcGktdGVzdC1rZXktbWF0ZXJpYWwtMzI=",
        "jobconnect.jwt.access-token-ttl-seconds=600",
        "jobconnect.jwt.refresh-token-ttl-seconds=3600"
})
class BusinessApiIntegrationTest {
    @Autowired private MockMvc mvc;
    @Autowired private JwtService jwtService;
    @MockitoBean private UserRepository users;
    @MockitoBean private CandidateService candidates;
    @MockitoBean private EmployerService employers;
    @MockitoBean private CompanyService companies;
    @MockitoBean private JobService jobs;
    private UUID userId;

    @BeforeEach
    void setUp() { userId = UUID.randomUUID(); }

    @Test
    void candidateProfileRequiresAuthentication() throws Exception {
        mvc.perform(get("/api/v1/candidates/me/profile"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().json("{\"code\":\"UNAUTHORIZED\"}"));
    }

    @Test
    void candidateCanReadOnlyOwnProfileThroughAuthenticatedPrincipal() throws Exception {
        CandidateProfile profile = new CandidateProfile();
        profile.setId(UUID.randomUUID());
        profile.setFullName("Candidate One");
        profile.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        profile.setUpdatedAt(profile.getCreatedAt());
        when(users.findByIdWithRole(userId)).thenReturn(Optional.of(user("CANDIDATE", (short) 1)));
        when(candidates.getProfile(userId)).thenReturn(profile);

        mvc.perform(get("/api/v1/candidates/me/profile").header("Authorization", bearer("CANDIDATE")))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"fullName\":\"Candidate One\"}"));
    }

    @Test
    void employerCannotReadCandidateProfile() throws Exception {
        when(users.findByIdWithRole(userId)).thenReturn(Optional.of(user("EMPLOYER", (short) 2)));

        mvc.perform(get("/api/v1/candidates/me/profile").header("Authorization", bearer("EMPLOYER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void duplicateCandidateSkillIdsAreRejectedAsBadRequest() throws Exception {
        when(users.findByIdWithRole(userId)).thenReturn(Optional.of(user("CANDIDATE", (short) 1)));
        UUID skillId = UUID.randomUUID();
        String body = "{\"skills\":[{\"skillId\":\"" + skillId + "\",\"proficiency\":\"ADVANCED\"},"
                + "{\"skillId\":\"" + skillId + "\",\"proficiency\":\"BASIC\"}]}";

        mvc.perform(put("/api/v1/candidates/me/skills").header("Authorization", bearer("CANDIDATE"))
                        .contentType("application/json").content(body))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("{\"code\":\"BAD_REQUEST\"}"));
    }

    @Test
    void employerCompanyCreationReturnsSafeCompanyResponse() throws Exception {
        when(users.findByIdWithRole(userId)).thenReturn(Optional.of(user("EMPLOYER", (short) 2)));
        Company company = new Company();
        company.setId(UUID.randomUUID());
        company.setName("JobConnect Demo");
        company.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        company.setUpdatedAt(company.getCreatedAt());
        when(companies.create(eq(userId), eq("JobConnect Demo"), any(), any(), any(), any(), any(), any())).thenReturn(company);

        mvc.perform(post("/api/v1/employers/me/company").header("Authorization", bearer("EMPLOYER"))
                        .contentType("application/json").content("{\"name\":\"JobConnect Demo\"}"))
                .andExpect(status().isCreated())
                .andExpect(content().json("{\"name\":\"JobConnect Demo\"}"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("owner"))));
    }

    @Test
    void invalidCompanyPayloadReturnsBadRequest() throws Exception {
        when(users.findByIdWithRole(userId)).thenReturn(Optional.of(user("EMPLOYER", (short) 2)));

        mvc.perform(post("/api/v1/employers/me/company").header("Authorization", bearer("EMPLOYER"))
                        .contentType("application/json").content("{\"name\":\" \"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void foreignCompanyIsHiddenAsNotFound() throws Exception {
        when(users.findByIdWithRole(userId)).thenReturn(Optional.of(user("EMPLOYER", (short) 2)));
        when(companies.getMine(userId)).thenThrow(new com.jobconnect.common.service.DomainException(404, "Company không tồn tại"));

        mvc.perform(get("/api/v1/employers/me/company").header("Authorization", bearer("EMPLOYER")))
                .andExpect(status().isNotFound())
                .andExpect(content().json("{\"code\":\"NOT_FOUND\"}"));
    }

    @Test
    void publicJobSearchReturnsPagedResponse() throws Exception {
        when(jobs.search(eq("java"), any(), any(), any(), any(), any(), any(), any(), any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));

        mvc.perform(get("/api/v1/jobs?q=java&page=0&size=20"))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"content\":[],\"page\":0,\"size\":20,\"totalElements\":0,\"totalPages\":0}"));
    }

    @Test
    void employerCannotSetJobStatusThroughCreationPayload() throws Exception {
        when(users.findByIdWithRole(userId)).thenReturn(Optional.of(user("EMPLOYER", (short) 2)));
        Category category = new Category();
        category.setId(UUID.randomUUID());
        category.setName("Engineering");
        Company company = new Company();
        company.setId(UUID.randomUUID());
        company.setName("Example Company");
        Job job = new Job();
        job.setId(UUID.randomUUID());
        job.setCategory(category);
        job.setCompany(company);
        job.setTitle("Backend Engineer");
        job.setDescription("Build services");
        job.setEmploymentType("FULL_TIME");
        job.setWorkplaceType("REMOTE");
        job.setStatus("OPEN");
        job.setPublishedAt(Instant.parse("2026-01-01T00:00:00Z"));
        job.setExpiresAt(Instant.parse("2030-01-01T00:00:00Z"));
        when(jobs.create(eq(userId), any(), anyString(), anyString(), any(), any(), anyString(), anyString(),
                any(), any(), any(), any(), any(), any())).thenReturn(job);
        String body = "{\"categoryId\":\"" + UUID.randomUUID() + "\",\"title\":\"Backend Engineer\","
                + "\"description\":\"Build services\",\"employmentType\":\"FULL_TIME\","
                + "\"workplaceType\":\"REMOTE\",\"expiresAt\":\"2030-01-01T00:00:00Z\",\"status\":\"HIDDEN\"}";

        mvc.perform(post("/api/v1/employers/me/jobs").header("Authorization", bearer("EMPLOYER"))
                        .contentType("application/json").content(body))
                .andExpect(status().isCreated())
                .andExpect(content().json("{\"status\":\"OPEN\"}"));
    }

    private String bearer(String role) { return "Bearer " + jwtService.createAccessToken(userId, role, 0); }

    private User user(String roleCode, short roleId) {
        Role role = new Role();
        role.setId(roleId);
        role.setCode(roleCode);
        User user = new User();
        user.setId(userId);
        user.setEmail("api@example.test");
        user.setRole(role);
        user.setActive(true);
        user.setTokenVersion(0);
        return user;
    }
}
