package com.jobconnect.candidate;

import com.jobconnect.candidate.service.CandidateService;
import com.jobconnect.security.AuthenticatedUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/candidates/me")
public class CandidateController {
    private final CandidateService candidates;

    public CandidateController(CandidateService candidates) {
        this.candidates = candidates;
    }

    @GetMapping("/profile")
    public CandidateProfileResponse getProfile(@AuthenticationPrincipal AuthenticatedUser principal) {
        return CandidateProfileResponse.from(candidates.getProfile(principal.getId()));
    }

    @PatchMapping("/profile")
    public CandidateProfileResponse updateProfile(@AuthenticationPrincipal AuthenticatedUser principal,
                                                  @Valid @RequestBody CandidateProfileRequest request) {
        CandidateProfile current = candidates.getProfile(principal.getId());
        return CandidateProfileResponse.from(candidates.updateProfile(principal.getId(), request.fullName(),
                value(request.phone(), current.getPhone()), value(request.headline(), current.getHeadline()),
                value(request.bio(), current.getBio()), value(request.location(), current.getLocation())));
    }

    @GetMapping("/skills")
    public List<CandidateSkillResponse> getSkills(@AuthenticationPrincipal AuthenticatedUser principal) {
        return candidates.listSkills(principal.getId()).stream().map(CandidateSkillResponse::from).toList();
    }

    @PutMapping("/skills")
    public List<CandidateSkillResponse> replaceSkills(@AuthenticationPrincipal AuthenticatedUser principal,
                                                       @Valid @RequestBody CandidateSkillsRequest request) {
        Map<UUID, String> skills = new HashMap<>();
        for (SkillSelection selection : request.skills()) {
            if (skills.containsKey(selection.skillId())) {
                throw new com.jobconnect.common.service.DomainException(400, "Không được gửi trùng skillId");
            }
            skills.put(selection.skillId(), selection.proficiency());
        }
        return candidates.replaceSkills(principal.getId(), skills).stream().map(CandidateSkillResponse::from).toList();
    }

    private static String value(String requested, String current) { return requested == null ? current : requested; }

    public record CandidateProfileRequest(@NotBlank @Size(max = 150) String fullName,
                                          @Size(max = 30) String phone,
                                          @Size(max = 200) String headline,
                                          String bio,
                                          @Size(max = 200) String location) { }
    public record CandidateSkillsRequest(@jakarta.validation.constraints.NotNull List<@Valid SkillSelection> skills) { }
    public record SkillSelection(@jakarta.validation.constraints.NotNull UUID skillId, @Size(max = 30) String proficiency) { }
    public record CandidateProfileResponse(UUID id, String fullName, String phone, String headline, String bio,
                                           String location, Instant createdAt, Instant updatedAt) {
        static CandidateProfileResponse from(CandidateProfile profile) {
            return new CandidateProfileResponse(profile.getId(), profile.getFullName(), profile.getPhone(),
                    profile.getHeadline(), profile.getBio(), profile.getLocation(), profile.getCreatedAt(), profile.getUpdatedAt());
        }
    }
    public record CandidateSkillResponse(UUID skillId, String name, String proficiency, Instant createdAt) {
        static CandidateSkillResponse from(CandidateSkill candidateSkill) {
            return new CandidateSkillResponse(candidateSkill.getSkill().getId(), candidateSkill.getSkill().getName(),
                    candidateSkill.getProficiency(), candidateSkill.getCreatedAt());
        }
    }
}
