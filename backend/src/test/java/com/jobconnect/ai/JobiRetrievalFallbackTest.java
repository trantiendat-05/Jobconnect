package com.jobconnect.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobconnect.ai.JobiDtos.*;
import com.jobconnect.common.service.DomainException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class JobiRetrievalFallbackTest {
    private final JobiKnowledgeRepository knowledge=mock(JobiKnowledgeRepository.class);
    private final JobiProviderGateway provider=mock(JobiProviderGateway.class);
    private final JobiIndexRepository index=mock(JobiIndexRepository.class);
    private final JobiDocumentBuilder docs=new JobiDocumentBuilder(new ObjectMapper().findAndRegisterModules());
    private final JobiRagService rag=new JobiRagService(knowledge,docs,index,provider,new JobiAiProperties(),Clock.fixed(JobiFixtures.NOW,ZoneOffset.UTC));
    private final StartedTurn turn=new StartedTurn(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),JobiFixtures.NOW.plusSeconds(25),false);
    private final Map<UUID,JobSnapshot> jobs=new LinkedHashMap<>();
    private List<UUID> lexical=List.of(),hard=List.of(),semantic=List.of();
    @BeforeEach void setup(){
        when(knowledge.lexical(any(),anyList(),anyInt(),any())).thenAnswer(a->((List<?>)a.getArgument(1)).isEmpty()?hard:lexical);
        when(knowledge.semantic(any(),any(),anyString(),anyInt(),any())).thenAnswer(a->semantic);
        when(knowledge.load(anyCollection())).thenAnswer(a->{Collection<UUID> ids=a.getArgument(0);return jobs.values().stream().filter(j->ids.contains(j.id())).toList();});
        when(index.fingerprints(anyCollection())).thenAnswer(a->{Map<UUID,String> result=new HashMap<>();Collection<UUID> ids=a.getArgument(0);ids.forEach(id->{if(jobs.containsKey(id))result.put(id,docs.fingerprint(jobs.get(id)));});return result;});
        float[] vector=new float[768];vector[0]=1;when(provider.embed(any(),eq(false),anyList(),any())).thenReturn(List.of(vector));
    }
    private JobSnapshot add(String title,String description){var j=JobiSearchRankerTest.job(title,description,null,null,"VND");jobs.put(j.id(),j);return j;}
    private SearchResult retrieve(Filters filters,List<String> words){return rag.retrieve(turn,"Việc Java",words,filters,null);}
    @Test void titleMatchRanksAboveIncidentalDescriptionEvenWhenSemanticRanksTheOtherFirst(){
        var incidental=add("Marketing","Phối hợp với Java");var exact=add("Java Engineer","Backend");
        lexical=List.of(exact.id(),incidental.id());hard=lexical;semantic=List.of(incidental.id(),exact.id());
        var result=retrieve(Filters.empty(),List.of("Java"));assertEquals(exact.id(),result.jobs().get(0).id());
    }
    @Test void provablyEmptyMandatorySetSkipsEmbeddingAndOffersAnExplicitFilterEdit(){
        when(knowledge.relaxations(anyMap(),isNull(),any())).thenReturn(List.of(JobiQueryPlanner.Field.LOCATION));
        var filters=new Filters("Java",null,null,"Đà Nẵng",null,null,null,null,null,List.of());
        var result=retrieve(filters,List.of("Java"));
        assertTrue(result.jobs().isEmpty());assertEquals(SearchStatus.NO_MATCH,result.status());
        assertTrue(result.suggestedQuestions().contains("Không giới hạn địa điểm nữa"));assertEquals("Đà Nẵng",filters.location());
        verifyNoInteractions(provider,index);
    }
    @Test void locationAloneCannotJustifyAnUnrelatedCardAndNoSecondEmbeddingCall(){
        var job=add("Java Engineer","Backend");hard=List.of(job.id());
        var filters=new Filters(null,null,null,"Hà Nội",null,null,null,null,null,List.of());
        var result=retrieve(filters,List.of("Kubernetes"));
        assertTrue(result.jobs().isEmpty());assertNotEquals(SearchStatus.MATCH,result.status());
        verify(provider,times(1)).embed(any(),eq(false),anyList(),any());
        verify(knowledge,times(2)).lexical(eq(filters),anyList(),eq(30),any());
    }
    @Test void unsupportedUnanchoredTermDoesNotFillCardsWithAnUnrelatedJob(){
        var job=add("Marketing","Truyền thông");hard=List.of(job.id());semantic=hard;
        var result=retrieve(Filters.empty(),List.of("NonexistentTechnology"));
        assertTrue(result.jobs().isEmpty());assertNotEquals(SearchStatus.MATCH,result.status());
    }
    @Test void semanticOutageStillReturnsRealKeywordResultsWithAWarning(){
        var job=add("Java Engineer","Backend");lexical=List.of(job.id());hard=lexical;
        when(provider.embed(any(),anyBoolean(),anyList(),any())).thenThrow(new DomainException(503,"isolated provider outage"));
        var result=retrieve(Filters.empty(),List.of("Java"));
        assertEquals(job.id(),result.jobs().get(0).id());assertFalse(result.semanticUsed());assertFalse(result.warnings().isEmpty());
    }
    @Test void unavailableKeywordAndSemanticSearchIs503NotASuccessfulNoMatch(){
        when(knowledge.lexical(any(),anyList(),anyInt(),any())).thenThrow(new DataAccessResourceFailureException("isolated SQL outage"));
        when(provider.embed(any(),anyBoolean(),anyList(),any())).thenThrow(new DomainException(503,"isolated provider outage"));
        assertEquals(503,assertThrows(DomainException.class,()->retrieve(Filters.empty(),List.of("Java"))).getStatus());
    }
    @Test void keywordFailureCanUseOnlyFreshVerifiedSemanticSources(){
        var job=add("Java Engineer","Backend");semantic=List.of(job.id());
        when(knowledge.lexical(any(),anyList(),anyInt(),any())).thenThrow(new DataAccessResourceFailureException("isolated branch failure"));
        var result=retrieve(Filters.empty(),List.of("Java"));
        assertEquals(job.id(),result.jobs().get(0).id());assertFalse(result.warnings().isEmpty());
    }
    @Test void earlyEmbeddingTimeoutKeepsVerifiedSqlMatches(){
        var job=add("Java Engineer","Backend");lexical=List.of(job.id());hard=lexical;
        when(provider.embed(any(),anyBoolean(),anyList(),any())).thenThrow(new DomainException(504,"deadline"));
        var result=retrieve(Filters.empty(),List.of("Java"));
        assertEquals(List.of(job),result.jobs());assertFalse(result.warnings().isEmpty());
        verify(provider).embed(any(),eq(false),anyList(),eq(turn.deadline().minusSeconds(4)));
    }
    @Test void aDeadlineTimeoutDoesNotSilentlyBecomeNoMatches(){
        hard=List.of(add("Marketing","Marketing").id());
        when(provider.embed(any(),anyBoolean(),anyList(),any())).thenThrow(new DomainException(504,"deadline"));
        assertEquals(504,assertThrows(DomainException.class,()->retrieve(Filters.empty(),List.of("Java"))).getStatus());
    }
    @Test void staleVectorIsDiscardedButCurrentKeywordSourceCanStillBeUsed(){
        var job=add("Java Engineer","Backend");lexical=List.of(job.id());hard=lexical;semantic=lexical;
        when(index.fingerprints(anyCollection())).thenReturn(Map.of(job.id(),"0".repeat(64)));
        var result=retrieve(Filters.empty(),List.of("Java"));
        assertEquals(job.id(),result.jobs().get(0).id());assertTrue(result.warnings().stream().anyMatch(w->w.contains("đã cũ")));
    }
    @Test void locationChangedBetweenSqlAndSourceReadIsRejectedRatherThanWeakeningTheFilter(){
        var job=add("Java Engineer","Backend");lexical=List.of(job.id());hard=lexical;semantic=lexical;
        var filters=new Filters(null,null,null,"Đà Nẵng",null,null,null,null,null,List.of());
        var result=retrieve(filters,List.of("Java"));
        assertTrue(result.jobs().isEmpty());assertEquals("Đà Nẵng",filters.location());
    }
    @Test void incompleteIndexWithNoVerifiedRelevanceIsReportedAsIncomplete(){
        var job=add("Marketing","Content");hard=List.of(job.id());
        when(knowledge.coverage(any(),anyString(),any(),any())).thenReturn(new JobiKnowledgeRepository.Coverage(10,2));
        var result=retrieve(Filters.empty(),List.of("NonexistentTerm"));
        assertTrue(result.jobs().isEmpty());assertEquals(SearchStatus.INCOMPLETE,result.status());
        assertTrue(result.warnings().stream().anyMatch(w->w.contains("chưa bao phủ")));
    }
    @Test void nullSalaryIsLabelledNearAndNotTreatedAsConfirmedSalary(){
        var job=add("Java Engineer","Backend");lexical=List.of(job.id());hard=lexical;
        var f=new Filters(null,null,null,null,null,null,new BigDecimal("10000000"),null,"VND",List.of());
        var result=retrieve(f,List.of("Java"));
        assertEquals(SearchStatus.NEAR,result.status());assertTrue(result.warnings().stream().anyMatch(w->w.contains("không được xem")));
    }
    @Test void relativeSalaryRevalidationRejectsNullEqualAndOtherCurrencies(){
        var high=JobiSearchRankerTest.job("Java Engineer","Backend",null,new BigDecimal("30000000"),"VND");
        var equal=JobiSearchRankerTest.job("Java Engineer","Backend",null,new BigDecimal("20000000"),"VND");
        var usd=JobiSearchRankerTest.job("Java Engineer","Backend",null,new BigDecimal("30000000"),"USD");
        var unknown=add("Java Engineer","Backend");for(var j:List.of(high,equal,usd))jobs.put(j.id(),j);
        var ids=List.of(unknown.id(),usd.id(),equal.id(),high.id());
        when(knowledge.lexical(any(),anyList(),anyInt(),any(),any())).thenReturn(ids);
        when(knowledge.semantic(any(),any(),anyString(),anyInt(),any(),any())).thenReturn(ids);
        var f=new Filters(null,null,null,null,null,null,new BigDecimal("20000000"),null,"VND",List.of());
        assertEquals(List.of(high.id()),rag.retrieveRelative(turn,"Java",List.of("Java"),f,new BigDecimal("20000000")).jobs().stream().map(JobSnapshot::id).toList());
    }
}
