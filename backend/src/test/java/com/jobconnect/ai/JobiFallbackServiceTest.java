package com.jobconnect.ai;

import com.jobconnect.ai.JobiDtos.*;
import com.jobconnect.ai.JobiQueryPlanner.Field;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class JobiFallbackServiceTest {
    private final JobiKnowledgeRepository knowledge=mock(JobiKnowledgeRepository.class);
    private final JobiFallbackService fallback=new JobiFallbackService(knowledge);
    @Test void diagnosisOnlyOffersUserControlledEditsAndNeverLoadsRelaxedCards(){
        var filters=new Filters("Java Fresher",null,null,"Hà Nội",null,null,null,null,null,List.of());
        when(knowledge.relaxations(anyMap(),isNull(),any())).thenReturn(List.of(Field.LOCATION,Field.EXPERIENCE));
        var result=fallback.diagnose(filters,null,JobiFixtures.NOW);
        assertEquals(List.of("Không giới hạn địa điểm nữa","Bỏ điều kiện kinh nghiệm"),result.questions());
        assertEquals("Hà Nội",filters.location());assertEquals("Java Fresher",filters.q());
        verify(knowledge,never()).load(anyCollection());verify(knowledge,never()).lexical(any(),anyList(),anyInt(),any());
    }
    @Test void diagnosisIsBoundedAndDoesNotOfferToRelaxVisibilityOrExpiry(){
        var f=new Filters("Java Fresher",UUID.randomUUID(),UUID.randomUUID(),"Hà Nội","FULL_TIME","REMOTE",new java.math.BigDecimal("10000000"),null,"VND",List.of(UUID.randomUUID()));
        when(knowledge.relaxations(anyMap(),any(),any())).thenAnswer(a->{Map<Field,Filters> choices=a.getArgument(0);assertTrue(choices.size()<=4);assertTrue(choices.containsKey(Field.LOCATION));return List.of();});
        fallback.diagnose(f,null,JobiFixtures.NOW);
        verify(knowledge,times(1)).relaxations(anyMap(),isNull(),any());
    }
    @Test void failedDiagnosticsDoNotPretendToKnowWhichConditionHasNoMatches(){
        when(knowledge.relaxations(anyMap(),any(),any())).thenThrow(new DataAccessResourceFailureException("isolated failure"));
        var result=fallback.diagnose(new Filters("Java",null,null,null,null,null,null,null,null,List.of()),null,JobiFixtures.NOW);
        assertFalse(result.warnings().isEmpty());assertTrue(result.questions().stream().noneMatch(q->q.startsWith("Bỏ")));
    }
    @Test void unfilteredSearchDoesNotRunPointlessDiagnosticQueries(){
        assertFalse(fallback.diagnose(Filters.empty(),null,JobiFixtures.NOW).questions().isEmpty());verifyNoInteractions(knowledge);
    }
    @Test void resultMessagesDistinguishNearNoMatchAndUnavailable(){
        assertTrue(JobiFallbackService.message(SearchStatus.NEAR).contains("gần phù hợp"));
        assertTrue(JobiFallbackService.message(SearchStatus.NO_MATCH).contains("chưa tìm được"));
        assertTrue(JobiFallbackService.message(SearchStatus.INCOMPLETE).contains("chưa đủ để kết luận"));
    }
}
