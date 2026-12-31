package com.jobconnect.application;

import com.jobconnect.application.service.ApplicationService;
import com.jobconnect.resume.ResumeStorage;
import com.jobconnect.security.AuthenticatedUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.time.Instant;
import java.util.UUID;

@RestController
public class ApplicationController {
    private final ApplicationService applications;
    private final ResumeStorage storage;
    public ApplicationController(ApplicationService applications, ResumeStorage storage) { this.applications = applications; this.storage = storage; }
    @PostMapping("/api/v1/jobs/{jobId}/applications") @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public ApplicationResponse apply(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID jobId, @Valid @RequestBody ApplyRequest request) { return ApplicationResponse.from(applications.apply(user.getId(), jobId, request.resumeId(), request.coverLetter())); }
    @GetMapping("/api/v1/candidates/me/applications") public Object mine(@AuthenticationPrincipal AuthenticatedUser user,@RequestParam(required=false) Integer page,@RequestParam(defaultValue="20") int size) { if(page==null)return applications.listMine(user.getId()).stream().map(ApplicationResponse::from).toList();return com.jobconnect.common.api.PageResponse.from(applications.page(user.getId(),com.jobconnect.common.api.Paging.of(page,size,null,"appliedAt,desc",java.util.Set.of("appliedAt"))),ApplicationResponse::from); }
    @GetMapping("/api/v1/candidates/me/applications/{applicationId}") public ApplicationResponse mine(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID applicationId) { return ApplicationResponse.from(applications.getMine(user.getId(), applicationId)); }
    @PostMapping("/api/v1/candidates/me/applications/{applicationId}/withdraw") public ApplicationResponse withdraw(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID applicationId) { return ApplicationResponse.from(applications.withdraw(user.getId(), applicationId)); }
    @GetMapping("/api/v1/employers/me/jobs/{jobId}/applications") public Object forJob(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID jobId,@RequestParam(required=false) Integer page,@RequestParam(defaultValue="20") int size) { if(page==null)return applications.listForJob(user.getId(), jobId).stream().map(ApplicationResponse::from).toList();return com.jobconnect.common.api.PageResponse.from(applications.pageForJob(user.getId(),jobId,com.jobconnect.common.api.Paging.of(page,size,null,"appliedAt,desc",java.util.Set.of("appliedAt"))),ApplicationResponse::from); }
    @GetMapping("/api/v1/employers/me/applications/{applicationId}") public ApplicationResponse forEmployer(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID applicationId) { return ApplicationResponse.from(applications.getForEmployer(user.getId(), applicationId)); }
    @PatchMapping("/api/v1/employers/me/applications/{applicationId}/status") public ApplicationResponse status(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID applicationId, @Valid @RequestBody StatusRequest request) { return ApplicationResponse.from(applications.updateStatus(user.getId(), applicationId, request.status())); }
    @GetMapping("/api/v1/employers/me/applications/{applicationId}/resume")
    public ResponseEntity<byte[]> resume(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID applicationId) throws IOException {
        Application app = applications.getForEmployer(user.getId(), applicationId);
        try (var input = storage.open(app.getResume().getStorageKey())) {
            return ResponseEntity.ok().contentType(MediaType.parseMediaType(app.getResume().getContentType()))
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + app.getResume().getOriginalFilename().replace("\"", "") + "\"")
                    .body(input.readAllBytes());
        }
    }
    public record ApplyRequest(@NotNull UUID resumeId, @Size(max = 20000) String coverLetter) { }
    public record StatusRequest(@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Pattern(regexp = "REVIEWING|ACCEPTED|REJECTED") String status) { }
    public record ApplicationResponse(UUID id, UUID candidateId, UUID jobId, UUID resumeId, String status, String coverLetter, Instant appliedAt, Instant updatedAt) {
        static ApplicationResponse from(Application a) { return new ApplicationResponse(a.getId(), a.getCandidate().getId(), a.getJob().getId(), a.getResume().getId(), a.getStatus(), a.getCoverLetter(), a.getAppliedAt(), a.getUpdatedAt()); }
    }
}
