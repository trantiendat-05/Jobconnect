package com.jobconnect.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobconnect.ai.JobiDtos.*;
import com.jobconnect.ai.JobiConversationRepository.StoredMessage;
import com.jobconnect.common.service.DomainException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class JobiGroundingTest {
    private final JobiKnowledgeRepository knowledge=mock(JobiKnowledgeRepository.class);private final JobiDocumentBuilder docs=new JobiDocumentBuilder(new ObjectMapper().findAndRegisterModules());private final Clock clock=Clock.fixed(JobiFixtures.NOW,ZoneOffset.UTC);
    @Test void salaryAndLinksAreRenderedFromTheDatabaseOnly(){
        var answers=new JobiAnswerAssembler(knowledge,docs,clock);var job=JobiFixtures.open();when(knowledge.load(anyCollection())).thenReturn(List.of(job));
        var stored=new StoredMessage(UUID.randomUUID(),"ASSISTANT","Kết quả",answers.blocks(List.of(job),List.of("salary")),answers.evidence(List.of(job)),JobiFixtures.NOW);
        var result=answers.hydrate(stored,new ProfileContext(List.of(),null));assertEquals("Chưa công bố mức lương",result.answerBlocks().get(0).text());assertEquals("/jobs/"+job.id(),result.jobs().get(0).jobUrl());
    }
    @Test void hiddenOrChangedHistoricalSourcesAreNotDisplayedAsCurrent(){
        var answers=new JobiAnswerAssembler(knowledge,docs,clock);var old=JobiFixtures.open();var stored=new StoredMessage(UUID.randomUUID(),"ASSISTANT","Kết quả",answers.blocks(List.of(old),List.of("requirements")),answers.evidence(List.of(old)),JobiFixtures.NOW);
        when(knowledge.load(anyCollection())).thenReturn(List.of(JobiFixtures.job("HIDDEN",JobiFixtures.NOW.plusSeconds(100),"Job","Nội dung")));
        assertTrue(answers.hydrate(stored,new ProfileContext(List.of(),null)).jobs().isEmpty());
        when(knowledge.load(anyCollection())).thenReturn(List.of(JobiFixtures.job("OPEN",JobiFixtures.NOW.plusSeconds(100),"Lương và nội dung đã đổi","Nội dung mới")));
        assertTrue(answers.hydrate(stored,new ProfileContext(List.of(),null)).jobs().isEmpty());
    }
    @Test void privateFieldsCannotBeSelectedByTheModel(){var answers=new JobiAnswerAssembler(knowledge,docs,clock);assertEquals(502,assertThrows(DomainException.class,()->answers.blocks(List.of(JobiFixtures.open()),List.of("password_hash"))).getStatus());}
    @Test void historyLoadsJobSourcesOnceForTheWholePage(){
        var answers=new JobiAnswerAssembler(knowledge,docs,clock);var job=JobiFixtures.open();when(knowledge.load(anyCollection())).thenReturn(List.of(job));
        var messages=java.util.stream.IntStream.range(0,10).mapToObj(i->new StoredMessage(UUID.randomUUID(),"ASSISTANT","Kết quả",answers.blocks(List.of(job),List.of("requirements")),answers.evidence(List.of(job)),JobiFixtures.NOW)).toList();
        assertEquals(10,answers.hydrateAll(messages,new ProfileContext(List.of(),null)).size());verify(knowledge,times(1)).load(anyCollection());
    }
    @Test void companyFieldsAreHydratedInOneBatchInsteadOfOneQueryPerField(){
        var answers=new JobiAnswerAssembler(knowledge,docs,clock);var company=JobiFixtures.open().company();when(knowledge.companies(anyCollection())).thenReturn(Map.of(company.id(),company));
        var blocks=List.of("name","description","website","address","industry","size").stream().map(field->new AnswerBlock("COMPANY_FIELD",company.id(),field,field,null)).toList();
        assertEquals(6,answers.hydrate(new StoredMessage(UUID.randomUUID(),"ASSISTANT","Thông tin công ty",blocks,List.of(),JobiFixtures.NOW),new ProfileContext(List.of(),null)).answerBlocks().size());verify(knowledge,times(1)).companies(anyCollection());verify(knowledge,never()).company(any());
    }
    @Test void adviceSuggestionsSurviveHistoryHydrationWithoutExposingInternalBlocks(){
        var answers=new JobiAnswerAssembler(knowledge,docs,clock);
        var blocks=List.of(new AnswerBlock("RESPONSE_KIND",null,"CV_ADVICE",null,null),
                new AnswerBlock("SUGGESTION",null,null,null,"Cách trình bày dự án trong CV?"),
                new AnswerBlock("SUGGESTION",null,null,null,"Xem https://malicious.test"));
        var stored=new StoredMessage(UUID.randomUUID(),"ASSISTANT","Tư vấn CV",blocks,List.of(),JobiFixtures.NOW);
        var result=answers.hydrate(stored,new ProfileContext(List.of(),null));
        assertEquals(List.of("Cách trình bày dự án trong CV?"),result.suggestedQuestions());
        assertTrue(result.answerBlocks().isEmpty());assertTrue(result.jobs().isEmpty());
    }
    @Test void adviceWithoutModelSuggestionsAndLegacyEmptyAnswersDoNotSuggestComparingNonexistentJobs(){
        var answers=new JobiAnswerAssembler(knowledge,docs,clock);
        for(var blocks:List.of(List.of(new AnswerBlock("RESPONSE_KIND",null,"INTERVIEW_PREPARATION",null,null)),List.<AnswerBlock>of())){
            var stored=new StoredMessage(UUID.randomUUID(),"ASSISTANT","Nội dung",blocks,List.of(),JobiFixtures.NOW);
            var result=answers.hydrate(stored,new ProfileContext(List.of(),null));
            assertFalse(result.suggestedQuestions().isEmpty());
            assertFalse(result.suggestedQuestions().contains("So sánh các vị trí này"));
        }
    }
    @Test void cachedQueryNeverCachesOrBypassesFreshJobEligibility(){
        var index=mock(JobiIndexRepository.class);var provider=mock(JobiProviderGateway.class);var rag=new JobiRagService(knowledge,docs,index,provider,new JobiAiProperties(),clock);rag.setQueryCache(new JobiQueryEmbeddingCache(clock));
        float[] vector=new float[768];vector[0]=1;var job=JobiFixtures.open();when(provider.embed(any(),eq(false),anyList(),any())).thenReturn(List.of(vector));when(knowledge.semantic(any(),any(),anyString(),anyInt(),any())).thenReturn(List.of(job.id()));when(knowledge.lexical(any(),any(),anyInt(),any())).thenReturn(List.of(job.id()));when(knowledge.load(anyCollection())).thenReturn(List.of(job));when(index.fingerprints(any())).thenReturn(Map.of(job.id(),docs.fingerprint(job)));
        var turn=new StartedTurn(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),JobiFixtures.NOW.plusSeconds(25),false);
        assertEquals(1,rag.retrievePublic(turn,"Việc làm Java",List.of("Java"),Filters.empty(),null).jobs().size());
        when(knowledge.load(anyCollection())).thenReturn(List.of(JobiFixtures.job("CLOSED",JobiFixtures.NOW.plusSeconds(100),"Job","Nội dung")));
        assertTrue(rag.retrievePublic(turn,"Việc làm Java",List.of("Java"),Filters.empty(),null).jobs().isEmpty());verify(provider,times(1)).embed(any(),eq(false),anyList(),any());verify(knowledge,times(2)).load(anyCollection());
    }
    @Test void explicitRetrievalPreservesRequestedCardOrderEvenWhenDatabaseOrderDiffers(){
        var first=JobiFixtures.open();var second=JobiFixtures.withId(first,UUID.randomUUID());
        var provider=mock(JobiProviderGateway.class);
        var rag=new JobiRagService(knowledge,docs,mock(JobiIndexRepository.class),provider,new JobiAiProperties(),clock);
        when(knowledge.load(anyCollection())).thenReturn(List.of(first,second));
        var turn=new StartedTurn(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),JobiFixtures.NOW.plusSeconds(25),false);
        assertEquals(List.of(second.id(),first.id()),rag.retrieve(turn,"so sánh",List.of(),Filters.empty(),List.of(second.id(),first.id())).jobs().stream().map(JobSnapshot::id).toList());
        verifyNoInteractions(provider);
    }
    @Test void privateContextIsNeverExposedAsPublicAnswerBlocks(){
        var answers=new JobiAnswerAssembler(knowledge,docs,clock);
        var stored=new StoredMessage(UUID.randomUUID(),"ASSISTANT","Kết quả",List.of(new AnswerBlock("SEARCH_CONTEXT",null,"v1",null,"private metadata")),List.of(),JobiFixtures.NOW);
        var result=answers.hydrate(stored,new ProfileContext(List.of(),null));
        assertTrue(result.answerBlocks().isEmpty());assertTrue(result.jobs().isEmpty());
    }
    @Test void relevanceExplanationsAreComputedFromFreshSourcesAndDisappearIfTheSourceChanges(){
        var answers=new JobiAnswerAssembler(knowledge,docs,clock);var job=JobiFixtures.open();when(knowledge.load(anyCollection())).thenReturn(List.of(job));
        var blocks=new ArrayList<>(answers.blocks(List.of(job),List.of("title")));blocks.add(new AnswerBlock("SEARCH_TERMS",job.id(),"v1",null,"Java\nKubernetes"));
        var stored=new StoredMessage(UUID.randomUUID(),"ASSISTANT","Gần phù hợp",blocks,answers.evidence(List.of(job)),JobiFixtures.NOW);
        var result=answers.hydrate(stored,new ProfileContext(List.of(),null));
        assertTrue(result.answerBlocks().stream().anyMatch(b->"NOTICE".equals(b.type())&&b.text().contains("Kubernetes")));
        when(knowledge.load(anyCollection())).thenReturn(List.of(JobiFixtures.job("CLOSED",job.expiresAt(),job.title(),job.description())));
        assertTrue(answers.hydrate(stored,new ProfileContext(List.of(),null)).answerBlocks().isEmpty());
    }
    @ParameterizedTest @ValueSource(strings={"CLOSED","HIDDEN","EXPIRED_BY_TIME"})
    void retrievalAlwaysRemovesIneligibleJobs(String status){
        var index=mock(JobiIndexRepository.class);var provider=mock(JobiProviderGateway.class);var settings=new JobiAiProperties();
        var rag=new JobiRagService(knowledge,docs,index,provider,settings,clock);
        var job=JobiFixtures.job(status.equals("EXPIRED_BY_TIME")?"OPEN":status,status.equals("EXPIRED_BY_TIME")?JobiFixtures.NOW:JobiFixtures.NOW.plusSeconds(100),"Job","Nội dung");
        when(provider.embed(any(),eq(false),anyList(),any())).thenReturn(List.of(new float[768]));when(knowledge.semantic(any(),any(),anyString(),anyInt(),any())).thenReturn(List.of(job.id()));when(knowledge.lexical(any(),any(),anyInt(),any())).thenReturn(List.of(job.id()));when(knowledge.load(anyCollection())).thenReturn(List.of(job));when(index.fingerprints(any())).thenReturn(Map.of(job.id(),docs.fingerprint(job)));
        assertTrue(rag.retrieve(new StartedTurn(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),JobiFixtures.NOW.plusSeconds(25),false),"Java",List.of("Java"),Filters.empty(),null).jobs().isEmpty());
    }
}
