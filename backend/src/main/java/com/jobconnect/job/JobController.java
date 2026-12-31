package com.jobconnect.job;

import com.jobconnect.common.api.PageResponse;
import com.jobconnect.common.api.Paging;
import com.jobconnect.job.service.JobService;
import com.jobconnect.security.AuthenticatedUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@RestController
public class JobController {
    private static final Set<String> SORT_FIELDS = Set.of("publishedAt", "title", "expiresAt", "salaryMin", "salaryMax", "createdAt");
    private final JobService jobs;

    public JobController(JobService jobs) { this.jobs = jobs; }

    @GetMapping("/api/v1/jobs")
    public PageResponse<JobResponse> search(@RequestParam(required = false) @Size(max = 200) String q,
                                            @RequestParam(required = false) UUID categoryId,
                                            @RequestParam(required = false) @Size(max = 200) String location,
                                            @RequestParam(required = false) @Size(max = 30) String employmentType,
                                            @RequestParam(required = false) @Size(max = 30) String workplaceType,
                                            @RequestParam(required = false) @DecimalMin("0.00") BigDecimal salaryMin,
                                            @RequestParam(required = false) @DecimalMin("0.00") BigDecimal salaryMax,
                                            @RequestParam(required = false) List<UUID> skillIds,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "20") int size,
                                            @RequestParam(required = false) String sort) {
        validateSalaryRange(salaryMin, salaryMax);
        Pageable pageable = Paging.of(page, size, sort, "publishedAt,desc", SORT_FIELDS);
        return PageResponse.from(jobs.search(q, categoryId, location, employmentType, workplaceType,
                salaryMin, salaryMax, skillIds, pageable), JobResponse::from);
    }

    @GetMapping("/api/v1/jobs/{jobId}")
    public JobResponse getPublic(@PathVariable UUID jobId) { return JobResponse.from(jobs.getPublic(jobId)); }

    @PostMapping("/api/v1/employers/me/jobs")
    @ResponseStatus(HttpStatus.CREATED)
    public JobResponse create(@AuthenticationPrincipal AuthenticatedUser principal,
                              @Valid @RequestBody JobRequest request) {
        validateSalaryRange(request.salaryMin(), request.salaryMax());
        return JobResponse.from(jobs.create(principal.getId(), request.categoryId(), request.title(), request.description(),
                request.requirements(), request.benefits(), request.employmentType(), request.workplaceType(),
                request.location(), request.salaryMin(), request.salaryMax(), request.currency(), request.expiresAt(), request.skillIds()));
    }

    @GetMapping("/api/v1/employers/me/jobs")
    public PageResponse<JobResponse> listMine(@AuthenticationPrincipal AuthenticatedUser principal,
                                              @RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "20") int size,
                                              @RequestParam(required = false) String sort) {
        Pageable pageable = Paging.of(page, size, sort, "publishedAt,desc", SORT_FIELDS);
        return PageResponse.from(jobs.listMine(principal.getId(), pageable), JobResponse::from);
    }

    @GetMapping("/api/v1/employers/me/jobs/{jobId}")
    public JobResponse getMine(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable UUID jobId) {
        return JobResponse.from(jobs.getMine(principal.getId(), jobId));
    }

    @PatchMapping("/api/v1/employers/me/jobs/{jobId}")
    public JobResponse update(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable UUID jobId,
                              @Valid @RequestBody JobRequest request) {
        validateSalaryRange(request.salaryMin(), request.salaryMax());
        return JobResponse.from(jobs.update(principal.getId(), jobId, request.categoryId(), request.title(), request.description(),
                request.requirements(), request.benefits(), request.employmentType(), request.workplaceType(),
                request.location(), request.salaryMin(), request.salaryMax(), request.currency(), request.expiresAt(), request.skillIds()));
    }

    @PostMapping("/api/v1/employers/me/jobs/{jobId}/close")
    public JobResponse close(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable UUID jobId) {
        return JobResponse.from(jobs.close(principal.getId(), jobId));
    }

    @GetMapping("/api/v1/admin/jobs")
    public PageResponse<JobResponse> listAll(@AuthenticationPrincipal AuthenticatedUser principal,
                                             @RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "20") int size,
                                             @RequestParam(required = false) String sort) {
        Pageable pageable = Paging.of(page, size, sort, "createdAt,desc", SORT_FIELDS);
        return PageResponse.from(jobs.listAll(principal.getId(), pageable), JobResponse::from);
    }

    @PostMapping("/api/v1/admin/jobs/{jobId}/hide")
    public JobResponse hide(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable UUID jobId) {
        return JobResponse.from(jobs.hide(principal.getId(), jobId));
    }

    private static void validateSalaryRange(BigDecimal minimum, BigDecimal maximum) {
        if (minimum != null && maximum != null && minimum.compareTo(maximum) > 0) {
            throw new com.jobconnect.common.service.DomainException(400, "Mức lương tối thiểu không được cao hơn mức tối đa");
        }
    }

    public record JobRequest(@NotNull UUID categoryId,
                             @NotBlank @Size(max = 200) String title,
                             @NotBlank String description,
                             String requirements,
                             String benefits,
                             @NotBlank @Size(max = 30) String employmentType,
                             @NotBlank @Size(max = 30) String workplaceType,
                             @Size(max = 200) String location,
                             @DecimalMin("0.00") BigDecimal salaryMin,
                             @DecimalMin("0.00") BigDecimal salaryMax,
                             @Size(min = 3, max = 3) String currency,
                             @NotNull @Future Instant expiresAt,
                             List<UUID> skillIds) { }
}
