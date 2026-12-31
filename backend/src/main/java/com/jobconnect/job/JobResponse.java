package com.jobconnect.job;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record JobResponse(UUID id, UUID companyId, String companyName, UUID categoryId, String categoryName,
                          String title, String description, String requirements, String benefits,
                          String employmentType, String workplaceType, String location,
                          BigDecimal salaryMin, BigDecimal salaryMax, String currency, String status,
                          Instant publishedAt, Instant expiresAt, java.util.List<UUID> skillIds) {
    public static JobResponse from(Job job) {
        return new JobResponse(job.getId(), job.getCompany().getId(), job.getCompany().getName(),
                job.getCategory().getId(), job.getCategory().getName(), job.getTitle(), job.getDescription(),
                job.getRequirements(), job.getBenefits(), job.getEmploymentType(), job.getWorkplaceType(),
                job.getLocation(), job.getSalaryMin(), job.getSalaryMax(), job.getCurrency(), job.getStatus(),
                job.getPublishedAt(), job.getExpiresAt(), job.getJobSkills().stream().map(s->s.getSkill().getId()).toList());
    }
}
