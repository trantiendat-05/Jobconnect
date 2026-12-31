package com.jobconnect.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobconnect.ai.JobiConversationContextService.State;
import com.jobconnect.ai.JobiConversationRepository.StoredMessage;
import com.jobconnect.ai.JobiDtos.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class JobiPresentationTest {
    @Test void skillsAreResolvedOnceForTheWholePageWithoutInventingMissingNames(){
        UUID skill=filters.skillIds().get(0);
        when(knowledge.criterionNames(anyCollection(),anyCollection())).thenReturn(List.of(
            new JobiKnowledgeRepository.CatalogTerm(skill,"skill","Spring Boot")));
        var message=message(List.of(contexts.block(state(List.of(),null))),List.of());
        var page=answers.hydrateAll(Collections.nCopies(20,message),profile);
        var criteria=page.get(0).presentation().criteria();
        assertEquals("Spring Boot",criteria.stream().filter(c->c.key().equals("SKILLS")).findFirst().orElseThrow().value());
        assertEquals("Fresher",criteria.stream().filter(c->c.key().equals("EXPERIENCE")).findFirst().orElseThrow().value());
        assertEquals("Java",criteria.stream().filter(c->c.key().equals("QUERY")).findFirst().orElseThrow().value());
        verify(knowledge).criterionNames(anyCollection(),anyCollection());
    }
    private final ObjectMapper json=new ObjectMapper().findAndRegisterModules();
    private final JobiConversationContextService contexts=new JobiConversationContextService(mock(JobiConversationRepository.class),json);
    private final JobiKnowledgeRepository knowledge=mock(JobiKnowledgeRepository.class);
    private final JobiAnswerAssembler answers=new JobiAnswerAssembler(knowledge,new JobiDocumentBuilder(json),Clock.fixed(JobiFixtures.NOW,ZoneOffset.UTC));
    private final ProfileContext profile=new ProfileContext(List.of(),null);
    private final Filters filters=new Filters("Java Fresher",UUID.randomUUID(),null,"Hà Nội","FULL_TIME","HYBRID",BigDecimal.valueOf(10000000),null,"VND",List.of(UUID.randomUUID()));
    private StoredMessage message(List<AnswerBlock> blocks,List<Evidence> evidence){return new StoredMessage(UUID.randomUUID(),"ASSISTANT","Nội dung",blocks,evidence,JobiFixtures.NOW);}
    private State state(List<Evidence> results,UUID selected){return new State(1,filters,"private internal query",List.of("Java"),results,selected,null);}
    @ParameterizedTest @EnumSource(SearchStatus.class)
    void preservesExplicitSearchOutcomesAndCriteriaWithoutAdditionalQueries(SearchStatus status){
        var stored=message(List.of(contexts.block(state(List.of(),null)),new AnswerBlock("SEARCH_STATE",null,status.name(),null,null)),List.of());
        var result=answers.hydrate(stored,profile);
        assertEquals(status,result.presentation().searchStatus());assertEquals("SEARCH",result.presentation().answerType());
        var location=result.presentation().criteria().stream().filter(c->"LOCATION".equals(c.key())).findFirst().orElseThrow();
        assertEquals("Hà Nội",location.value());assertEquals("Không giới hạn địa điểm nữa",location.clearQuestion());
        assertTrue(result.jobs().isEmpty());verify(knowledge,times(1)).load(anyCollection());verify(knowledge).criterionNames(anyCollection(),anyCollection());verifyNoMoreInteractions(knowledge);
    }
    @Test void detailUsesTheOriginalOrdinalAcrossReloadRatherThanItsSingleCardIndex() throws Exception {
        var first=JobiFixtures.open();var second=JobiFixtures.withId(first,UUID.randomUUID());
        when(knowledge.load(anyCollection())).thenReturn(List.of(second));
        var evidence=answers.evidence(List.of(first,second));
        var blocks=new ArrayList<>(answers.blocks(List.of(second),List.of("requirements")));
        blocks.add(contexts.block(state(evidence,second.id())));blocks.add(new AnswerBlock("SEARCH_STATE",null,"MATCH",null,null));
        var stored=message(blocks,answers.evidence(List.of(second)));
        var immediate=answers.hydrate(stored,profile);var reloaded=answers.hydrateAll(List.of(stored),profile).get(0);
        assertEquals("JOB_DETAIL",reloaded.presentation().answerType());
        assertEquals(List.of(new JobPosition(second.id(),2)),reloaded.presentation().positions());
        assertEquals(immediate.presentation(),reloaded.presentation());
        String publicJson=json.writeValueAsString(reloaded);
        assertFalse(publicJson.contains("SEARCH_CONTEXT"));assertFalse(publicJson.contains("private internal query"));
        assertFalse(publicJson.contains(first.id().toString()));assertFalse(publicJson.contains("selectedJobId"));
    }
    @Test void hiddenOrChangedSourcesOverrideOldMatchAndRemoveCardPositions(){
        var job=JobiFixtures.open();var evidence=answers.evidence(List.of(job));
        var stored=message(List.of(contexts.block(state(evidence,null)),new AnswerBlock("SEARCH_STATE",null,"MATCH",null,null)),evidence);
        when(knowledge.load(anyCollection())).thenReturn(List.of(JobiFixtures.job("CLOSED",job.expiresAt(),job.title(),job.description())));
        var result=answers.hydrate(stored,profile);
        assertTrue(result.jobs().isEmpty());assertTrue(result.presentation().positions().isEmpty());
        assertTrue(result.presentation().dataChanged());assertEquals(SearchStatus.INCOMPLETE,result.presentation().searchStatus());
    }
    @Test void adviceAndClarificationRemainDistinctFromDatabaseSearch(){
        var advice=answers.hydrate(message(List.of(new AnswerBlock("RESPONSE_KIND",null,"CV_ADVICE",null,null)),List.of()),profile);
        assertEquals("CV_ADVICE",advice.presentation().answerType());assertNull(advice.presentation().searchStatus());assertTrue(advice.presentation().criteria().isEmpty());
        var clarify=answers.hydrate(message(List.of(new AnswerBlock("RESPONSE_KIND",null,"FOLLOW_UP",null,null),contexts.block(state(List.of(),null))),List.of()),profile);
        assertTrue(clarify.presentation().needsClarification());assertEquals("CLARIFICATION",clarify.presentation().answerType());assertFalse(clarify.presentation().criteria().isEmpty());
    }
    @Test void legacyOrMalformedPrivateMetadataDoesNotInventSearchStatus(){
        assertNull(answers.hydrate(message(List.of(),List.of()),profile).presentation());
        assertNull(answers.hydrate(message(List.of(new AnswerBlock("SEARCH_CONTEXT",null,"v1",null,"invalid")),List.of()),profile).presentation());
    }
    @Test void relativeSalaryIsNotPresentedAsAGuaranteedMinimum(){
        var s=new State(1,filters,"query",List.of(),List.of(),null,BigDecimal.valueOf(20000000));
        var result=JobiPresentation.of(message(List.of(contexts.block(s)),List.of()),List.of(),false);
        assertTrue(result.criteria().stream().filter(c->c.key().equals("SALARY")).findFirst().orElseThrow().value().startsWith("Trần lương công bố >"));
    }
    @Test void wholeHistoryPageRetainsBatchedHydration(){
        var stored=message(List.of(contexts.block(state(List.of(),null))),List.of());
        assertEquals(20,answers.hydrateAll(Collections.nCopies(20,stored),profile).size());verify(knowledge,times(1)).load(anyCollection());
    }
}
