package com.jobconnect.ai;

import com.jobconnect.ai.JobiDtos.*;
import com.jobconnect.common.service.DomainException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

@Service
@ConditionalOnProperty(prefix="jobconnect.ai",name="enabled",havingValue="true")
public class JobiIndexService {
    private final JobiKnowledgeRepository knowledge;private final JobiDocumentBuilder documents;private final JobiIndexRepository tasks;private final JobiProviderGateway provider;private final JobiAiProperties settings;private final Clock clock;
    public JobiIndexService(JobiKnowledgeRepository knowledge,JobiDocumentBuilder documents,JobiIndexRepository tasks,JobiProviderGateway provider,JobiAiProperties settings,Clock clock){this.knowledge=knowledge;this.documents=documents;this.tasks=tasks;this.provider=provider;this.settings=settings;this.clock=clock;}
    public void enqueue(UUID jobId){
        var job=knowledge.load(jobId);if(job.isEmpty()||!job.get().isPublic(clock.instant())){tasks.invalidate(jobId);return;}
        tasks.enqueueSnapshot(job.get(),documents.fingerprint(job.get()));
    }
    public int reconcile(){
        var ids=knowledge.allJobIds();
        for(int start=0;start<ids.size();start+=200){
            var batch=ids.subList(start,Math.min(ids.size(),start+200));
            var tracked=tasks.trackedSources(batch);
            for(var job:knowledge.load(batch)){
                var known=tracked.get(job.id());
                if(!job.isPublic(clock.instant())){
                    if(known!=null)enqueue(job.id()); // confirm eligibility again before invalidating
                    continue;
                }
                String fingerprint=documents.fingerprint(job);
                if(known==null||!known.contains(fingerprint))tasks.enqueueSnapshot(job,fingerprint);
            }
        }
        return ids.size();
    }
    @Scheduled(fixedDelayString="${jobconnect.ai.reconcile-delay-ms:600000}",initialDelayString="${jobconnect.ai.reconcile-initial-ms:60000}")
    public void scheduledReconcile(){if(settings.isIndexerEnabled())reconcile();}
    @Scheduled(fixedDelayString="${jobconnect.ai.index-delay-ms:30000}",initialDelayString="${jobconnect.ai.index-initial-ms:90000}")
    public void scheduledBatch(){if(settings.isIndexerEnabled())processBatch(1);}
    public int processBatch(int limit){
        int processed=0;
        for(int i=0;i<Math.min(10,Math.max(0,limit));i++){
            var claimed=tasks.claim();if(claimed.isEmpty())break;IndexTask task=claimed.get();
            try{
                var source=knowledge.load(task.jobId());
                if(source.isEmpty()||!source.get().isPublic(clock.instant())){tasks.invalidate(task.jobId());continue;}
                var document=documents.build(source.get());
                if(!document.fingerprint().equals(task.fingerprint())){tasks.finishTask(task,"SKIPPED","SOURCE_CHANGED",clock.instant());enqueue(task.jobId());continue;}
                if(tasks.reuseUnchangedContent(task,document)){processed++;continue;}
                var vectors=provider.embed(task.id(),true,document.chunks(),clock.instant().plusSeconds(settings.getRequestTimeoutSeconds()));
                var fresh=knowledge.load(task.jobId());
                if(fresh.isEmpty()||!fresh.get().isPublic(clock.instant())){tasks.invalidate(task.jobId());continue;}
                if(!documents.fingerprint(fresh.get()).equals(document.fingerprint())){tasks.finishTask(task,"SKIPPED","SOURCE_CHANGED",clock.instant());enqueue(task.jobId());continue;}
                if(tasks.publish(task,document,vectors))processed++;
            }catch(DomainException e){
                boolean quota=e.getStatus()==429;int attempt=task.attempts()+1;
                Instant next=quota?clock.instant().plusSeconds(90):clock.instant().plusSeconds(Math.min(900,30L*(1L<<Math.min(attempt,5))));
                if(quota&&(e.getMessage().contains("hôm nay")||e.getMessage().contains("trong ngày")))next=clock.instant().atZone(ZoneOffset.UTC).toLocalDate().plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
                if(e instanceof JobiProviderGateway.ProviderFailure failure){
                    Instant advised=clock.instant().plusSeconds(failure.retrySeconds);
                    if(advised.isAfter(next))next=advised;
                }
                boolean charged=!quota||e instanceof JobiProviderGateway.ProviderFailure failure&&failure.providerRejected();
                tasks.finishTask(task,attempt>=5&&charged?"FAILED":"RETRY",quota?"FREE_TIER_LIMIT":"PROVIDER_UNAVAILABLE",next);
                if(quota)break;
            }catch(RuntimeException e){tasks.finishTask(task,"FAILED","INDEX_CONTRACT_FAILURE",clock.instant());}
        }
        return processed;
    }
}
