package com.jobconnect.resume;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.*;
import org.slf4j.LoggerFactory;
import java.time.*;
import java.util.*;

@Component
@EnableScheduling
@ConditionalOnProperty(name={"jobconnect.storage.enabled","jobconnect.storage.reconcile-enabled"},havingValue="true")
public class ResumeReconciliation {
 private final SupabaseResumeStorage storage; private final ResumeRepository resumes;
 public ResumeReconciliation(SupabaseResumeStorage s,ResumeRepository r){storage=s;resumes=r;}
 @Scheduled(fixedDelayString="${jobconnect.storage.reconcile-delay-ms:3600000}",initialDelayString="${jobconnect.storage.reconcile-delay-ms:3600000}")
 public void reconcile(){try{List<String> candidates=new ArrayList<>();Instant cutoff=Instant.now().minus(Duration.ofHours(24));for(int offset=0;;offset+=100){var page=storage.list(offset);if(page==null||!page.isArray())throw new IllegalStateException();for(var item:page){String key="jobconnect/"+item.path("name").asText();String created=item.path("created_at").asText();if(key.matches("jobconnect/[a-f0-9-]{36}")&&!created.isBlank()&&Instant.parse(created).isBefore(cutoff))candidates.add(key);}if(page.size()<100)break;}for(String key:candidates){if(!resumes.existsByStorageKey(key)){try{storage.delete(key);}catch(RuntimeException e){LoggerFactory.getLogger(getClass()).warn("Resume orphan cleanup failed; next scheduled scan will retry");}}}}catch(RuntimeException e){LoggerFactory.getLogger(getClass()).warn("Resume reconciliation aborted safely; next scheduled scan will retry");}}
}
