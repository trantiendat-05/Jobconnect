package com.jobconnect.ai;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class JobiDtos {
    private JobiDtos() { }
    public record ChatRequest(@NotNull UUID clientRequestId, @NotBlank @Size(max=2000) String content,
                              boolean useProfile, @Valid Filters filters, @Size(min=2,max=3) List<@NotNull UUID> compareJobIds) { }
    public record Filters(@Size(max=200) String q, UUID categoryId, UUID companyId, @Size(max=200) String location,
                          @Size(max=30) String employmentType, @Size(max=30) String workplaceType,
                          @DecimalMin("0") @Digits(integer=12,fraction=2) BigDecimal salaryMin, @DecimalMin("0") @Digits(integer=12,fraction=2) BigDecimal salaryMax,
                          @Pattern(regexp="[A-Za-z]{3}") String currency, @Size(max=30) List<@NotNull UUID> skillIds) {
        public static Filters empty(){return new Filters(null,null,null,null,null,null,null,null,null,List.of());}
    }
    public record Conversation(UUID id,String title,Instant createdAt,Instant updatedAt) { }
    public record Page<T>(List<T> content,int page,int size,long totalElements,int totalPages) { }
    public record Skill(UUID id,String name,String description,boolean active) { }
    public record Company(UUID id,String name,String description,String website,String industry,String size,String address,String logoUrl) { }
    public record JobSnapshot(UUID id,String title,String description,String requirements,String benefits,
                              String employmentType,String workplaceType,String location,BigDecimal salaryMin,BigDecimal salaryMax,
                              String currency,String status,Instant publishedAt,Instant expiresAt,Company company,
                              UUID categoryId,String categoryName,String categoryDescription,List<Skill> skills) {
        public boolean isPublic(Instant now){return "OPEN".equals(status)&&expiresAt!=null&&expiresAt.isAfter(now);}
    }
    public record JobCard(UUID jobId,String title,UUID companyId,String companyName,String companyLogoUrl,
                          String categoryName,String location,String employmentType,String workplaceType,
                          BigDecimal salaryMin,BigDecimal salaryMax,String currency,Instant expiresAt,
                          List<String> matchedSkills,List<String> missingSkills,String jobUrl,String companyUrl) { }
    public record Evidence(UUID jobId,String fingerprint,String field) { }
    public record AnswerBlock(String type,UUID resourceId,String field,String label,String text) { }
    /** Safe UI projection of persisted search state; excludes private context and fingerprints. */
    public record Criterion(String key,String label,String value,String clearQuestion) { }
    public record JobPosition(UUID jobId,int ordinal) { }
    public record Presentation(String answerType,SearchStatus searchStatus,List<Criterion> criteria,
                               List<JobPosition> positions,boolean needsClarification,boolean dataChanged) { }
    public record Message(UUID id,String role,String content,List<AnswerBlock> answerBlocks,List<JobCard> jobs,
                          List<Evidence> sources,List<String> suggestedQuestions,Instant createdAt,Instant verifiedAt,
                          Presentation presentation) {
        public Message(UUID id,String role,String content,List<AnswerBlock> answerBlocks,List<JobCard> jobs,
                       List<Evidence> sources,List<String> suggestedQuestions,Instant createdAt,Instant verifiedAt){
            this(id,role,content,answerBlocks,jobs,sources,suggestedQuestions,createdAt,verifiedAt,null);
        }
    }
    public record Turn(UUID turnId,UUID clientRequestId,String status,Message userMessage,Message assistantMessage,
                       Filters appliedFilters,boolean usedProfile,Instant verifiedAt,List<String> warnings) { }
    public record ProfileContext(List<String> skills,String location) { }
    public record Intent(String intent,String query,List<String> keywords,String location,String categoryName,
                         String companyName,List<String> skillNames,String workplaceType,String employmentType,
                         BigDecimal salaryMin,BigDecimal salaryMax,String currency,boolean followUp) { }
    public record GroundedPlan(List<UUID> jobIds,List<String> fields) { }
    public record Advice(String text,List<String> suggestedQuestions) { }
    public record IndexedDocument(JobSnapshot job,String fingerprint,List<String> chunks) { }
    public record IndexTask(UUID id,UUID jobId,String fingerprint,UUID leaseToken,int attempts) { }
    public record StartedTurn(UUID id,UUID candidateId,UUID conversationId,UUID requestId,Instant deadline,boolean replay) { }
    /** Internal retrieval outcomes; not Job/Application statuses and not a public request contract. */
    public enum SearchStatus { MATCH, NEAR, NO_MATCH, INCOMPLETE }
    public record SearchResult(List<JobSnapshot> jobs,boolean semanticUsed,List<String> warnings,
                               SearchStatus status,List<String> suggestedQuestions) {
        public SearchResult(List<JobSnapshot> jobs,boolean semanticUsed,List<String> warnings){
            this(jobs,semanticUsed,warnings,jobs.isEmpty()?(warnings.isEmpty()?SearchStatus.NO_MATCH:SearchStatus.INCOMPLETE):SearchStatus.MATCH,List.of());
        }
        public SearchResult { jobs=List.copyOf(jobs);warnings=List.copyOf(warnings);suggestedQuestions=List.copyOf(suggestedQuestions); }
    }
    public record Usage(String kind,UUID callId,Instant startedAt,String status,Integer inputTokens,Integer outputTokens) { }
}
