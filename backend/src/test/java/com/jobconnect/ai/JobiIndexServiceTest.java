package com.jobconnect.ai;

import com.jobconnect.ai.JobiDtos.*;
import com.jobconnect.common.service.DomainException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class JobiIndexServiceTest {
    private final JobiKnowledgeRepository knowledge=mock(JobiKnowledgeRepository.class);private final JobiDocumentBuilder documents=new JobiDocumentBuilder(new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules());private final JobiIndexRepository tasks=mock(JobiIndexRepository.class);private final JobiProviderGateway provider=mock(JobiProviderGateway.class);
    private final JobiIndexService index=new JobiIndexService(knowledge,documents,tasks,provider,new JobiAiProperties(),Clock.fixed(JobiFixtures.NOW,ZoneOffset.UTC));
    private IndexTask task(){return new IndexTask(UUID.randomUUID(),JobiFixtures.JOB,documents.fingerprint(JobiFixtures.open()),UUID.randomUUID(),0);}
    @Test void reconciliationSkipsMatchingChunksAndAlreadyQueuedFingerprints(){
        var ids=List.of(JobiFixtures.JOB);
        when(knowledge.allJobIds()).thenReturn(ids);
        when(knowledge.load(ids)).thenReturn(List.of(JobiFixtures.open()));
        when(tasks.trackedSources(ids)).thenReturn(Map.of(JobiFixtures.JOB,Set.of(task().fingerprint())));
        assertEquals(1,index.reconcile());
        verify(tasks,never()).enqueueSnapshot(any(),anyString());
        verify(knowledge,never()).load(any(UUID.class));
        verifyNoInteractions(provider);
    }
    @Test void staleSourceIsQueuedAndNotEmbeddedDuringReconciliation(){
        var ids=List.of(JobiFixtures.JOB);
        when(knowledge.allJobIds()).thenReturn(ids);
        when(knowledge.load(ids)).thenReturn(List.of(JobiFixtures.open()));
        when(tasks.trackedSources(ids)).thenReturn(Map.of(JobiFixtures.JOB,Set.of("old")));
        index.reconcile();
        verify(tasks).enqueueSnapshot(eq(JobiFixtures.open()),eq(task().fingerprint()));
        verifyNoInteractions(provider);
    }
    @Test void temporaryOutagesBackOffAndStopAfterFiveActualCalls(){
        var first=task();
        var second=new IndexTask(first.id(),first.jobId(),first.fingerprint(),first.leaseToken(),1);
        var last=new IndexTask(first.id(),first.jobId(),first.fingerprint(),first.leaseToken(),4);
        when(tasks.claim()).thenReturn(Optional.of(first),Optional.of(second),Optional.of(last));
        when(knowledge.load(JobiFixtures.JOB)).thenReturn(Optional.of(JobiFixtures.open()));
        when(provider.embed(any(),eq(true),anyList(),any())).thenThrow(new DomainException(503,"busy"));
        index.processBatch(3);
        verify(tasks).finishTask(first,"RETRY","PROVIDER_UNAVAILABLE",JobiFixtures.NOW.plusSeconds(60));
        verify(tasks).finishTask(second,"RETRY","PROVIDER_UNAVAILABLE",JobiFixtures.NOW.plusSeconds(120));
        verify(tasks).finishTask(eq(last),eq("FAILED"),eq("PROVIDER_UNAVAILABLE"),any());
    }
    @ParameterizedTest @ValueSource(strings={"CLOSED","HIDDEN"}) void invalidatesNonPublicJobWithoutEmbedding(String status){when(knowledge.load(JobiFixtures.JOB)).thenReturn(Optional.of(JobiFixtures.job(status,JobiFixtures.NOW.plusSeconds(100),"Job","Nội dung")));index.enqueue(JobiFixtures.JOB);verify(tasks).invalidate(JobiFixtures.JOB);verifyNoInteractions(provider);}
    @Test void expiredOpenJobIsNeverEmbedded(){when(knowledge.load(JobiFixtures.JOB)).thenReturn(Optional.of(JobiFixtures.job("OPEN",JobiFixtures.NOW,"Job","Nội dung")));index.enqueue(JobiFixtures.JOB);verify(tasks).invalidate(JobiFixtures.JOB);verifyNoInteractions(provider);}
    @Test void enqueuesDurablyWithoutCallingProvider(){when(knowledge.load(JobiFixtures.JOB)).thenReturn(Optional.of(JobiFixtures.open()));index.enqueue(JobiFixtures.JOB);verify(tasks).enqueueSnapshot(eq(JobiFixtures.open()),anyString());verifyNoInteractions(provider);}
    @Test void unchangedChunkContentReusesVectors(){var task=task();when(tasks.claim()).thenReturn(Optional.of(task));when(knowledge.load(JobiFixtures.JOB)).thenReturn(Optional.of(JobiFixtures.open()));when(tasks.reuseUnchangedContent(eq(task),any())).thenReturn(true);assertEquals(1,index.processBatch(1));verifyNoInteractions(provider);}
    @Test void closingDuringEmbeddingPreventsPublish(){var task=task();when(tasks.claim()).thenReturn(Optional.of(task));when(knowledge.load(JobiFixtures.JOB)).thenReturn(Optional.of(JobiFixtures.open()),Optional.of(JobiFixtures.job("CLOSED",JobiFixtures.NOW.plusSeconds(100),"Job","Nội dung")));when(provider.embed(any(),eq(true),anyList(),any())).thenReturn(List.of(new float[768]));index.processBatch(1);verify(tasks).invalidate(JobiFixtures.JOB);verify(tasks,never()).publish(any(),any(),any());}
    @Test void freeTierThrottleRetriesWithoutBusyLoop(){var task=task();when(tasks.claim()).thenReturn(Optional.of(task));when(knowledge.load(JobiFixtures.JOB)).thenReturn(Optional.of(JobiFixtures.open()));when(provider.embed(any(),eq(true),anyList(),any())).thenThrow(new DomainException(429,"Free Tier"));index.processBatch(10);verify(tasks,times(1)).claim();verify(tasks).finishTask(eq(task),eq("RETRY"),eq("FREE_TIER_LIMIT"),any());}
}
