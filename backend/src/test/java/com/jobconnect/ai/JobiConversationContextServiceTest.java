package com.jobconnect.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobconnect.ai.JobiConversationContextService.State;
import com.jobconnect.ai.JobiConversationRepository.*;
import com.jobconnect.ai.JobiDtos.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JobiConversationContextServiceTest {
    private final JobiConversationRepository repo=mock(JobiConversationRepository.class);
    private final JobiConversationContextService contexts=new JobiConversationContextService(repo,new ObjectMapper().findAndRegisterModules());
    private final UUID candidate=UUID.randomUUID(),conversation=UUID.randomUUID(),first=UUID.randomUUID(),second=UUID.randomUUID();
    private final Filters filters=new Filters("Java Fresher",null,null,"Hà Nội",null,null,null,null,null,List.of());
    private Evidence evidence(UUID id){return new Evidence(id,"a".repeat(64),"job");}
    private ContextTurn turn(List<AnswerBlock> blocks,List<Evidence> sources,Filters f){return new ContextTurn(f,new StoredMessage(UUID.randomUUID(),"ASSISTANT","Answer",blocks,sources,JobiFixtures.NOW));}
    @Test void privateContextRoundTripsWithAllResultPositionsAndUsesCandidateOwnership(){
        var state=new State(1,filters,"Java Fresher",List.of("Java","Fresher"),List.of(evidence(first),evidence(second)),second,null);
        when(repo.latestContext(candidate,conversation)).thenReturn(Optional.of(turn(List.of(contexts.block(state)),List.of(),filters)));
        var loaded=contexts.load(candidate,conversation).orElseThrow();
        assertEquals(state,loaded);verify(repo).latestContext(candidate,conversation);
    }
    @Test void latestAdviceDoesNotResurrectAnOlderNonemptySearch(){
        assertTrue(contexts.decode(turn(List.of(new AnswerBlock("RESPONSE_KIND",null,"CV_ADVICE",null,null)),List.of(),Filters.empty())).isEmpty());
        verifyNoInteractions(repo);
    }
    @Test void legacyResultsUseCardBlockOrderInsteadOfSourceOrDatabaseOrder(){
        var blocks=List.of(new AnswerBlock("JOB_FIELD",second,"title",null,null),new AnswerBlock("JOB_FIELD",first,"title",null,null));
        var state=contexts.decode(turn(blocks,List.of(evidence(first),evidence(second)),filters)).orElseThrow();
        assertEquals(List.of(second,first),state.ids());
    }
    @Test void emptySearchRetainsCriteriaForLaterRelaxationWithoutInventingCards(){
        var state=new State(1,filters,"Java Fresher",List.of("Java","Fresher"),List.of(),null,null);
        var loaded=contexts.decode(turn(List.of(contexts.block(state)),List.of(),filters)).orElseThrow();
        assertEquals(filters,loaded.filters());assertTrue(loaded.ids().isEmpty());
    }
    @Test void invalidVersionBrokenJsonAndDuplicateIdsFailClosed(){
        var invalid=List.of(new AnswerBlock("SEARCH_CONTEXT",null,"v2",null,"{}"),
                new AnswerBlock("SEARCH_CONTEXT",null,"v1",null,"invalid-json"),
                contexts.block(new State(1,filters,"Java",List.of(),List.of(evidence(first),evidence(first)),null,null)),
                contexts.block(new State(1,filters,"Java",List.of(),List.of(evidence(first)),second,null)));
        for(var block:invalid)assertTrue(contexts.decode(turn(List.of(block),List.of(evidence(first)),filters)).isEmpty());
    }
    @Test void detailsKeepTheOriginalSearchListWhileNewSearchReplacesIt(){
        var state=new State(1,filters,"Java",List.of("Java"),List.of(evidence(first),evidence(second)),null,null);
        assertEquals(List.of(first,second),contexts.results(state,List.of(evidence(second)),true,second).ids());
        assertEquals(List.of(second),contexts.results(state,List.of(evidence(second)),false,null).ids());
        assertNull(contexts.results(state,List.of(evidence(second)),false,null).selectedJobId());
    }
}
