package com.jobconnect.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobconnect.ai.JobiConversationContextService.State;
import com.jobconnect.ai.JobiDtos.*;
import com.jobconnect.ai.JobiIntentService.*;
import com.jobconnect.ai.JobiQueryPlanner.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.*;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class JobiQueryPlannerTest {
    @org.junit.jupiter.api.Test void explicitStrictSalaryUsesThePublishedUpperBoundRatherThanInclusiveOverlap(){
        var input=new JobiDtos.Intent("JOB_SEARCH","việc lương trên 10 triệu",List.of(),null,null,null,List.of(),null,null,
            new java.math.BigDecimal("10000000"),null,"VND",false);
        var rag=org.mockito.Mockito.mock(JobiRagService.class);
        var filters=new JobiDtos.Filters(null,null,null,null,null,null,input.salaryMin(),null,"VND",List.of());
        org.mockito.Mockito.when(rag.filters(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any())).thenReturn(filters);
        var planner=new JobiQueryPlanner(rag,org.mockito.Mockito.mock(JobiKnowledgeRepository.class),org.mockito.Mockito.mock(JobiDocumentBuilder.class),java.time.Clock.systemUTC());
        var decision=new JobiIntentService.Decision(JobiIntent.JOB_SEARCH,null,JobiIntentService.Action.SEARCH,input);
        var result=planner.plan("Tìm việc lương trên 10 triệu",null,decision,Optional.empty());
        assertEquals(input.salaryMin(),result.state().salaryAbove());
    }
    private final JobiKnowledgeRepository knowledge=mock(JobiKnowledgeRepository.class);
    private final JobiProviderGateway provider=mock(JobiProviderGateway.class);
    private final JobiDocumentBuilder docs=new JobiDocumentBuilder(new ObjectMapper().findAndRegisterModules());
    private final Clock clock=Clock.fixed(JobiFixtures.NOW,ZoneOffset.UTC);
    private final JobiRagService rag=new JobiRagService(knowledge,docs,mock(JobiIndexRepository.class),provider,new JobiAiProperties(),clock);
    private final JobiQueryPlanner planner=new JobiQueryPlanner(rag,knowledge,docs,clock);
    private final List<JobSnapshot> jobs=IntStream.range(0,5).mapToObj(i->JobiFixtures.withId(JobiFixtures.open(),UUID.randomUUID())).toList();
    @BeforeEach void setup(){
        when(knowledge.load(anyCollection())).thenReturn(List.of(jobs.get(4),jobs.get(2),jobs.get(0),jobs.get(3),jobs.get(1)));
        when(knowledge.catalogTerms()).thenReturn(List.of(new JobiKnowledgeRepository.CatalogTerm(null,"location","Đà Nẵng"),
                new JobiKnowledgeRepository.CatalogTerm(null,"location","Hà Nội"),new JobiKnowledgeRepository.CatalogTerm(null,"location","TP.HCM")));
    }
    private State state(){return state(new Filters("Java Backend Fresher",null,null,"Hà Nội","FULL_TIME","HYBRID",null,null,null,List.of()));}
    private State state(Filters filters){return new State(1,filters,"Việc Java Backend Fresher tại Hà Nội",List.of("Java","Backend","Fresher"),jobs.stream().map(j->new Evidence(j.id(),docs.fingerprint(j),"job")).toList(),null,null);}
    private Plan local(String text,State previous){return planner.plan(text,null,planner.local(text).orElseThrow(),Optional.ofNullable(previous));}

    @Test void locationChangeRetainsPositionExperienceAndEmploymentButNeverEmbedsOldCity(){
        var plan=local("Chỉ lấy ở Đà Nẵng",state());
        assertNull(plan.clarification());assertEquals("Đà Nẵng",plan.state().filters().location());
        assertEquals("Java Backend Fresher",plan.state().filters().q());assertEquals("FULL_TIME",plan.state().filters().employmentType());
        assertFalse(plan.state().query().contains("Hà Nội"));assertTrue(plan.state().query().contains("Đà Nẵng"));
        verifyNoInteractions(provider);
    }
    @Test void clearingLocationDoesNotResurrectItInQueryOrFilters(){
        var plan=local("Không giới hạn địa điểm nữa",state());
        assertNull(plan.state().filters().location());assertFalse(plan.state().query().contains("Hà Nội"));
        assertEquals("Java Backend Fresher",plan.state().filters().q());
    }
    @Test void clearingExperienceKeepsOtherKeywordsAndNeverCreatesAnEmploymentEnum(){
        var plan=local("Bỏ điều kiện kinh nghiệm",state());
        assertEquals("Java Backend",plan.state().filters().q());assertFalse(plan.state().query().contains("Fresher"));
        assertFalse(plan.state().keywords().contains("Fresher"));assertEquals("FULL_TIME",plan.state().filters().employmentType());
    }
    @Test void newTopicResetsAllUnrequestedFiltersAndSources(){
        var intent=new Intent("JOB_SEARCH","Marketing",List.of("Marketing"),null,null,null,List.of(),null,null,null,null,null,true);
        var decision=new Decision(JobiIntent.JOB_SEARCH,null,Action.SEARCH,intent,new Edit(Mode.RESET,List.of(),null,false));
        var plan=planner.plan("Chuyển sang tìm Marketing",null,decision,Optional.of(state()));
        assertEquals("Marketing",plan.state().filters().q());assertNull(plan.state().filters().location());
        assertNull(plan.state().filters().employmentType());assertTrue(plan.state().results().isEmpty());
        assertFalse(plan.state().query().contains("Java"));
    }
    @Test void explicitClientFilterWinsOverNaturalLanguagePatch(){
        var client=new Filters(null,null,null,"TP.HCM",null,null,null,null,null,List.of());
        var plan=planner.plan("Chỉ lấy ở Đà Nẵng",client,planner.local("Chỉ lấy ở Đà Nẵng").orElseThrow(),Optional.of(state()));
        assertEquals("TP.HCM",plan.state().filters().location());
    }
    @Test void secondAndFifthJobsReferToDisplayedOrderRatherThanDatabaseReturnOrder(){
        var second=local("Công việc thứ hai yêu cầu kỹ năng gì?",state());
        assertEquals(List.of(jobs.get(1).id()),second.ids());assertTrue(second.fields().contains("requirements"));
        assertEquals(5,second.state().results().size());assertEquals(jobs.get(1).id(),second.state().selectedJobId());
        var fifth=local("Công việc thứ 5 có quyền lợi gì?",second.state());
        assertEquals(List.of(jobs.get(4).id()),fifth.ids());assertTrue(fifth.fields().contains("benefits"));
        verifyNoInteractions(provider);
    }
    @ParameterizedTest @ValueSource(strings={"Yêu cầu của vị trí thứ hai là gì?","Yêu cầu của vị trí thứ 2 là gì?","Kỹ năng của công việc thứ hai gồm những gì?","Mức lương của tin số 2 như thế nào?","Mô tả của job thứ hai"})
    void fieldFirstQuestionsIncludingTheUiButtonUseLocalContextWithoutGemini(String question){
        var plan=local(question,state());assertNull(plan.clarification());assertEquals(List.of(jobs.get(1).id()),plan.ids());
        assertTrue(plan.direct());verifyNoInteractions(provider);
    }
    @Test void fieldFirstCannotSilentlyChooseBetweenMultipleOrdinalsOrDifferentActions(){
        assertTrue(planner.local("Yêu cầu của vị trí thứ hai và thứ ba là gì?").isEmpty());
        assertTrue(planner.local("Công ty của vị trí thứ hai là gì?").isEmpty());
        assertNotNull(local("Yêu cầu của vị trí thứ 9 là gì?",state()).clarification());
        assertNotNull(local("Yêu cầu của vị trí thứ hai là gì?",null).clarification());
        verifyNoInteractions(provider);
    }
    @Test void selectedJobPronounIsResolvedButAnAmbiguousPronounAsks(){
        assertNotNull(local("Công việc này yêu cầu gì?",state()).clarification());
        var selected=local("Công việc thứ hai yêu cầu gì?",state());
        assertEquals(List.of(jobs.get(1).id()),local("Công việc này yêu cầu gì?",selected.state()).ids());
        assertNotNull(local("Công việc thứ 0 yêu cầu gì?",selected.state()).clarification());
    }
    @Test void selectedJobDescriptionAndWorkArrangementUseTheActualRequestedFields(){
        assertTrue(local("Công việc thứ hai mô tả gì?",state()).fields().contains("description"));
        assertTrue(local("Công việc thứ hai có loại hình và hình thức làm việc gì?",state()).fields().containsAll(List.of("employmentType","workplaceType")));
    }
    @ParameterizedTest @ValueSource(strings={"Công việc thứ 6 yêu cầu gì?","Công việc thứ 0 yêu cầu gì?","Công việc thứ 21 yêu cầu gì?"})
    void invalidOrMissingOrdinalsAskRatherThanSelectingAnotherJob(String question){
        assertNotNull(local(question,state()).clarification());
    }
    @Test void missingSearchContextDoesNotTriggerAnUnrelatedSearch(){
        assertNotNull(local("Chỉ lấy ở Đà Nẵng",null).clarification());
        verifyNoInteractions(provider);
    }
    @Test void changedOrClosedSourceCannotBeReplacedByAnotherResult(){
        when(knowledge.load(anyCollection())).thenReturn(jobs.subList(0,4));
        assertNotNull(local("Công việc thứ hai yêu cầu gì?",state()).clarification());
        var closed=JobiFixtures.withId(JobiFixtures.job("CLOSED",JobiFixtures.NOW.plusSeconds(100),"Java","changed"),jobs.get(1).id());
        when(knowledge.load(anyCollection())).thenReturn(List.of(closed));
        assertNotNull(local("Công việc thứ hai yêu cầu gì?",state()).clarification());
    }
    @Test void higherSalaryNeedsAnUnambiguousAnchorAndCurrency(){
        assertNotNull(local("Có cái nào lương cao hơn không?",state()).clarification());
        var f=new Filters("Java",null,null,"Hà Nội",null,null,new BigDecimal("10000000"),null,"VND",List.of());
        var plan=local("Có cái nào lương cao hơn không?",state(f));
        assertEquals(new BigDecimal("10000000"),plan.state().salaryAbove());
        assertEquals("VND",plan.state().filters().currency());assertEquals("Java",plan.state().filters().q());
        var noCurrency=new Filters("Java",null,null,null,null,null,new BigDecimal("10000000"),null,null,List.of());
        assertNotNull(local("Có cái nào lương cao hơn không?",state(noCurrency)).clarification());
    }
    @Test void unpublishedSelectedSalaryDoesNotBecomeAnInventedAnchor(){
        State selected=local("Công việc thứ hai yêu cầu gì?",state()).state();
        when(knowledge.load(jobs.get(1).id())).thenReturn(Optional.of(jobs.get(1)));
        assertNotNull(local("Có cái nào lương cao hơn không?",selected).clarification());
    }
    @Test void selectedPublishedMaximumIsARealAnchorRatherThanAnArbitraryPercentage(){
        var base=jobs.get(1);
        var priced=new JobSnapshot(base.id(),base.title(),base.description(),base.requirements(),base.benefits(),base.employmentType(),base.workplaceType(),base.location(),new BigDecimal("15000000"),new BigDecimal("20000000"),"VND",base.status(),base.publishedAt(),base.expiresAt(),base.company(),base.categoryId(),base.categoryName(),base.categoryDescription(),base.skills());
        var current=new ArrayList<>(jobs);current.set(1,priced);
        when(knowledge.load(anyCollection())).thenReturn(current);when(knowledge.load(priced.id())).thenReturn(Optional.of(priced));
        var previous=new State(1,state().filters(),state().query(),state().keywords(),current.stream().map(j->new Evidence(j.id(),docs.fingerprint(j),"job")).toList(),priced.id(),null);
        var plan=local("Có cái nào lương cao hơn không?",previous);
        assertNull(plan.clarification());assertEquals(new BigDecimal("20000000"),plan.state().salaryAbove());
        assertEquals("VND",plan.state().filters().currency());assertEquals("Java Backend Fresher",plan.state().filters().q());
    }
    @Test void clearingSalaryRemovesBothBoundsCurrencyAndRelativeConstraint(){
        var f=new Filters("Java",null,null,null,null,null,new BigDecimal("10000000"),new BigDecimal("30000000"),"VND",List.of());
        State prior=state(f);prior=new State(1,f,prior.query(),prior.keywords(),prior.results(),null,new BigDecimal("10000000"));
        var plan=local("Bỏ điều kiện lương",prior);
        assertNull(plan.state().salaryAbove());assertNull(plan.state().filters().salaryMin());assertNull(plan.state().filters().salaryMax());assertNull(plan.state().filters().currency());
    }
    @Test void higherSalaryDoesNotSilentlyRemoveAnIncompatibleMaximum(){
        var f=new Filters("Java",null,null,null,null,null,new BigDecimal("10000000"),new BigDecimal("10000000"),"VND",List.of());
        assertNotNull(local("Có cái nào lương cao hơn không?",state(f)).clarification());
    }
    @Test void unknownReplacementSkillDoesNotKeepTheOldSkillOrDropTheRequestedOne(){
        var intent=new Intent("JOB_SEARCH",null,List.of(),null,null,null,List.of("UnknownSkill"),null,null,null,null,null,true);
        var decision=new Decision(JobiIntent.FOLLOW_UP,JobiIntent.JOB_SEARCH,Action.SEARCH,intent);
        assertNotNull(planner.plan("Đổi kỹ năng",null,decision,Optional.of(state())).clarification());
    }
    @ParameterizedTest @ValueSource(strings={"backend","Back-end","Frontend","Full stack"})
    void anUnknownPositionWordIsPreservedAsMandatoryTextRatherThanAnUnresolvableSkill(String name){
        UUID java=UUID.randomUUID();when(knowledge.resolveName("skills","Java")).thenReturn(Optional.of(java));
        var intent=new Intent("JOB_SEARCH","Java "+name+" Fresher",List.of("Java",name,"Fresher"),"Đà Nẵng",null,null,List.of("Java",name),null,null,null,null,null,false);
        var plan=planner.plan("Tìm việc Java "+name+" mới tốt nghiệp ở Đà Nẵng",null,new Decision(JobiIntent.JOB_SEARCH,null,Action.SEARCH,intent),Optional.empty());
        assertNull(plan.clarification());assertEquals(List.of(java),plan.state().filters().skillIds());
        assertTrue(plan.state().filters().q().contains(JobiSearchTerms.positionKeyword(name)));assertTrue(plan.state().filters().q().contains("Fresher"));
        assertEquals("Đà Nẵng",plan.state().filters().location());verifyNoInteractions(provider);
    }
    @Test void aRealCatalogSkillNamedBackendStillUsesItsActualId(){
        UUID id=UUID.randomUUID();when(knowledge.resolveName("skills","Backend")).thenReturn(Optional.of(id));
        var intent=new Intent("JOB_SEARCH","Backend",List.of("Backend"),null,null,null,List.of("Backend"),null,null,null,null,null,false);
        var plan=planner.plan("Tìm việc Backend",null,new Decision(JobiIntent.JOB_SEARCH,null,Action.SEARCH,intent),Optional.empty());
        assertNull(plan.clarification());assertEquals(List.of(id),plan.state().filters().skillIds());
    }
    @Test void genericComparisonKeepsTheFirstThreeDisplayedIdsInTheirOriginalOrder(){
        var plan=local("So sánh mức lương và yêu cầu của các vị trí này",state());
        assertEquals(jobs.subList(0,3).stream().map(JobSnapshot::id).toList(),plan.ids());
        assertEquals(List.of("title","salary","requirements"),plan.fields());
    }
    @Test void canonicalCatalogAliasDoesNotBecomeAnExtraMandatoryTitlePhrase(){
        UUID java=UUID.randomUUID();var filter=new Filters(null,null,null,null,null,null,null,null,null,List.of(java));
        var intent=new Intent("JOB_SEARCH","Việc làm Lập trình Java",List.of("Lập trình Java"),null,null,null,List.of(),null,null,null,null,null,false);
        var decision=new Decision(JobiIntent.JOB_SEARCH,null,Action.SEARCH,intent);
        var plan=planner.plan("Tìm việc Java",filter,decision,Optional.empty(),true);
        assertNull(plan.state().filters().q());assertEquals(List.of(java),plan.state().filters().skillIds());
    }
    @Test void structuredSkillAlternativesKeepOrSemanticsWithoutInventingAllSkillRequirements(){
        UUID java=UUID.randomUUID(),python=UUID.randomUUID();
        when(knowledge.resolveName("skills","Java")).thenReturn(Optional.of(java));when(knowledge.resolveName("skills","Python")).thenReturn(Optional.of(python));
        var intent=new Intent("JOB_SEARCH","Java hoặc Python",List.of("Java","Python"),null,null,null,List.of("Java","Python"),null,null,null,null,null,false);
        var plan=planner.plan("Tìm việc Java hoặc Python",null,new Decision(JobiIntent.JOB_SEARCH,null,Action.SEARCH,intent),Optional.empty());
        assertNull(plan.state().filters().q());assertEquals(List.of(java,python),plan.state().filters().skillIds());
    }
}
