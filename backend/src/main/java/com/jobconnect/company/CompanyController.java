package com.jobconnect.company;

import com.jobconnect.common.api.PageResponse;
import com.jobconnect.common.api.Paging;
import com.jobconnect.company.service.CompanyService;
import com.jobconnect.job.JobResponse;
import com.jobconnect.job.service.JobService;
import com.jobconnect.security.AuthenticatedUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

@RestController
public class CompanyController {
    private final CompanyService companies;
    private final JobService jobs;

    public CompanyController(CompanyService companies, JobService jobs) {
        this.companies = companies;
        this.jobs = jobs;
    }

    @PostMapping("/api/v1/employers/me/company")
    @ResponseStatus(HttpStatus.CREATED)
    public CompanyResponse create(@AuthenticationPrincipal AuthenticatedUser principal,
                                  @Valid @RequestBody CompanyRequest request) {
        return CompanyResponse.from(companies.create(principal.getId(), request.name(), request.description(),
                request.website(), request.industry(), request.size(), request.address(), request.logoUrl()));
    }

    @GetMapping("/api/v1/employers/me/company")
    public CompanyResponse getMine(@AuthenticationPrincipal AuthenticatedUser principal) {
        return CompanyResponse.from(companies.getMine(principal.getId()));
    }

    @PatchMapping("/api/v1/employers/me/company")
    public CompanyResponse updateMine(@AuthenticationPrincipal AuthenticatedUser principal,
                                      @Valid @RequestBody CompanyRequest request) {
        Company current = companies.getMine(principal.getId());
        return CompanyResponse.from(companies.updateMine(principal.getId(), request.name(),
                value(request.description(), current.getDescription()), value(request.website(), current.getWebsite()),
                value(request.industry(), current.getIndustry()), value(request.size(), current.getSize()),
                value(request.address(), current.getAddress()), value(request.logoUrl(), current.getLogoUrl())));
    }

    @GetMapping("/api/v1/companies/{companyId}")
    public CompanyResponse getPublic(@PathVariable UUID companyId) {
        return CompanyResponse.from(companies.getPublic(companyId));
    }

    @GetMapping("/api/v1/companies/{companyId}/jobs")
    public PageResponse<JobResponse> getPublicJobs(@PathVariable UUID companyId,
                                                   @RequestParam(defaultValue = "0") int page,
                                                   @RequestParam(defaultValue = "20") int size,
                                                   @RequestParam(required = false) String sort) {
        Pageable pageable = Paging.of(page, size, sort, "publishedAt,desc", Set.of("publishedAt", "title", "expiresAt"));
        return PageResponse.from(jobs.listCompanyJobs(companyId, pageable), JobResponse::from);
    }

    private static String value(String requested, String current) { return requested == null ? current : requested; }

    public record CompanyRequest(@NotBlank @Size(max = 200) String name,
                                 String description,
                                 @Size(max = 2048) @jakarta.validation.constraints.Pattern(regexp="(https?://[^\\s]+)?") String website,
                                 @Size(max = 150) String industry,
                                 @Size(max = 50) String size,
                                 @Size(max = 300) String address,
                                 @Size(max = 2048) @jakarta.validation.constraints.Pattern(regexp="(https?://[^\\s]+)?") String logoUrl) { }
    public record CompanyResponse(UUID id, String name, String description, String website, String industry,
                                  String size, String address, String logoUrl, Instant createdAt, Instant updatedAt) {
        static CompanyResponse from(Company company) {
            return new CompanyResponse(company.getId(), company.getName(), company.getDescription(), company.getWebsite(),
                    company.getIndustry(), company.getSize(), company.getAddress(), company.getLogoUrl(),
                    company.getCreatedAt(), company.getUpdatedAt());
        }
    }
}
