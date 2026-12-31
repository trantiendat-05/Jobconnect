package com.jobconnect.resume;

import com.jobconnect.common.service.DomainException;
import com.jobconnect.resume.service.ResumeService;
import com.jobconnect.security.AuthenticatedUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/candidates/me/resumes")
public class ResumeController {
    private final ResumeService resumes;
    private final ResumeStorage storage;
    public ResumeController(ResumeService resumes, ResumeStorage storage) { this.resumes = resumes; this.storage = storage; }
    @GetMapping public Object list(@AuthenticationPrincipal AuthenticatedUser user,@RequestParam(required=false) Integer page,@RequestParam(defaultValue="20") int size) { if(page==null)return resumes.list(user.getId()).stream().map(ResumeResponse::from).toList();return com.jobconnect.common.api.PageResponse.from(resumes.page(user.getId(),com.jobconnect.common.api.Paging.of(page,size,null,"createdAt,desc",java.util.Set.of("createdAt"))),ResumeResponse::from); }
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public ResumeResponse upload(@AuthenticationPrincipal AuthenticatedUser user, @RequestPart("file") MultipartFile file, @RequestPart("title") @NotBlank @Size(max=150) String title) throws IOException {
        if (file.isEmpty() || file.getOriginalFilename() == null || file.getContentType() == null) throw new DomainException(400, "File CV không hợp lệ");
        ResumeStorage.StoredObject stored = storage.store(file.getInputStream(), file.getOriginalFilename(), file.getContentType(), file.getSize());
        try { return ResumeResponse.from(resumes.registerUploadedObject(user.getId(), title, stored.storageKey(), file.getOriginalFilename(), file.getContentType(), stored.size())); }
        catch (RuntimeException failure) { try { storage.delete(stored.storageKey()); } catch (RuntimeException cleanupFailure) { failure.addSuppressed(cleanupFailure); } throw failure; }
    }
    @PatchMapping("/{resumeId}") public ResumeResponse update(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID resumeId, @Valid @RequestBody UpdateResumeRequest request) { return ResumeResponse.from(resumes.updateMetadata(user.getId(), resumeId, request.title())); }
    @GetMapping("/{resumeId}") public ResumeResponse get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID resumeId) { return ResumeResponse.from(resumes.getOwned(user.getId(), resumeId)); }
    @PatchMapping("/{resumeId}/default") public ResumeResponse setDefault(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID resumeId) { return ResumeResponse.from(resumes.setDefault(user.getId(), resumeId)); }
    @DeleteMapping("/{resumeId}") public ResponseEntity<Void> delete(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID resumeId) { storage.requireWritable(); String key = resumes.delete(user.getId(), resumeId); try { storage.delete(key); return ResponseEntity.ok().build(); } catch (RuntimeException failure) { return ResponseEntity.accepted().build(); } }
    @GetMapping("/{resumeId}/download") public ResponseEntity<byte[]> download(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID resumeId) throws IOException {
        Resume resume = resumes.getOwned(user.getId(), resumeId);
        try (var input = storage.open(resume.getStorageKey())) { return ResponseEntity.ok().contentType(MediaType.parseMediaType(resume.getContentType())).header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + resume.getOriginalFilename().replace("\"", "") + "\"").body(input.readAllBytes()); }
    }
    public record UpdateResumeRequest(@NotBlank @Size(max=150) String title) { }
    public record ResumeResponse(UUID id, String title, String originalFilename, String contentType, Long fileSizeBytes, boolean defaultResume, Instant createdAt, Instant updatedAt) {
        static ResumeResponse from(Resume resume) { return new ResumeResponse(resume.getId(), resume.getTitle(), resume.getOriginalFilename(), resume.getContentType(), resume.getFileSizeBytes(), Boolean.TRUE.equals(resume.getDefaultResume()), resume.getCreatedAt(), resume.getUpdatedAt()); }
    }
}
