package com.jobconnect.savedjob;

import com.jobconnect.security.AuthenticatedUser;
import com.jobconnect.savedjob.service.SavedJobService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/candidates/me/saved-jobs")
public class SavedJobController {
    private final SavedJobService savedJobs;
    public SavedJobController(SavedJobService savedJobs) { this.savedJobs = savedJobs; }
    @PutMapping("/{jobId}") public SavedJobResponse save(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID jobId) { return SavedJobResponse.from(savedJobs.save(user.getId(), jobId)); }
    @GetMapping public Object list(@AuthenticationPrincipal AuthenticatedUser user,@RequestParam(required=false) Integer page,@RequestParam(defaultValue="20") int size) { if(page==null)return savedJobs.list(user.getId()).stream().map(SavedJobResponse::from).toList();return com.jobconnect.common.api.PageResponse.from(savedJobs.page(user.getId(),com.jobconnect.common.api.Paging.of(page,size,null,"createdAt,desc",java.util.Set.of("createdAt"))),SavedJobResponse::from); }
    @DeleteMapping("/{jobId}") public ResponseEntity<Void> remove(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID jobId) { savedJobs.unsave(user.getId(), jobId); return ResponseEntity.noContent().build(); }
    public record SavedJobResponse(UUID id, UUID jobId, Instant createdAt) { static SavedJobResponse from(SavedJob saved) { return new SavedJobResponse(saved.getId(), saved.getJob().getId(), saved.getCreatedAt()); } }
}
