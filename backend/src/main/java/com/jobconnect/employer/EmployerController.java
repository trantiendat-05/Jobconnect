package com.jobconnect.employer;

import com.jobconnect.employer.service.EmployerService;
import com.jobconnect.security.AuthenticatedUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/employers/me/profile")
public class EmployerController {
    private final EmployerService employers;

    public EmployerController(EmployerService employers) { this.employers = employers; }

    @GetMapping
    public EmployerProfileResponse getProfile(@AuthenticationPrincipal AuthenticatedUser principal) {
        return EmployerProfileResponse.from(employers.getProfile(principal.getId()));
    }

    @PatchMapping
    public EmployerProfileResponse updateProfile(@AuthenticationPrincipal AuthenticatedUser principal,
                                                  @Valid @RequestBody EmployerProfileRequest request) {
        EmployerProfile current = employers.getProfile(principal.getId());
        return EmployerProfileResponse.from(employers.updateProfile(principal.getId(), request.fullName(),
                request.phone() == null ? current.getPhone() : request.phone(),
                request.jobTitle() == null ? current.getJobTitle() : request.jobTitle()));
    }

    public record EmployerProfileRequest(@NotBlank @Size(max = 150) String fullName,
                                         @Size(max = 30) String phone,
                                         @Size(max = 150) String jobTitle) { }
    public record EmployerProfileResponse(UUID id, String fullName, String phone, String jobTitle,
                                          Instant createdAt, Instant updatedAt) {
        static EmployerProfileResponse from(EmployerProfile profile) {
            return new EmployerProfileResponse(profile.getId(), profile.getFullName(), profile.getPhone(),
                    profile.getJobTitle(), profile.getCreatedAt(), profile.getUpdatedAt());
        }
    }
}
