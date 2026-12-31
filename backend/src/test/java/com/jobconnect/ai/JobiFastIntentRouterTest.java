package com.jobconnect.ai;

import com.jobconnect.ai.JobiDtos.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JobiFastIntentRouterTest {
    @Test void companyInformationRequiresAnExactUniqueDatabaseMatch(){
        UUID id=UUID.randomUUID();
        when(knowledge.uniqueCompany("Công ty Công nghệ Mây Lụa")).thenReturn(Optional.of(id));
        var answer=router.route("Cho mình thông tin về Công ty Công nghệ Mây Lụa?").orElseThrow();
        assertEquals("COMPANY_QA",answer.intent().intent());
        assertEquals(id,answer.filters().companyId());
        assertTrue(router.route("Thông tin về công ty này").isEmpty());
        assertTrue(router.route("Thông tin về Công ty Công nghệ Mây Lụa và mức lương").isEmpty());
    }
    private final JobiKnowledgeRepository knowledge=mock(JobiKnowledgeRepository.class);
    private final UUID java=UUID.randomUUID(),javascript=UUID.randomUUID(),marketing=UUID.randomUUID();
    private final JobiFastIntentRouter router=new JobiFastIntentRouter(knowledge,Clock.fixed(JobiFixtures.NOW,ZoneOffset.UTC));
    @BeforeEach void catalog(){when(knowledge.catalogTerms()).thenReturn(List.of(new JobiKnowledgeRepository.CatalogTerm(java,"skill","Java"),new JobiKnowledgeRepository.CatalogTerm(javascript,"skill","JavaScript"),new JobiKnowledgeRepository.CatalogTerm(marketing,"category","Marketing"),new JobiKnowledgeRepository.CatalogTerm(null,"location","Hà Nội")));}
    @Test void commonSearchUsesExactRealCatalogIdsAndKeepsVietnameseQuery(){var d=router.route("Tìm việc Java đang tuyển").orElseThrow();assertTrue(d.filters().skillIds().isEmpty());assertEquals(List.of("Java"),d.intent().keywords());assertEquals("Việc làm Java",d.intent().query());assertTrue(d.publicQuery());assertEquals(List.of("JavaScript"),router.route("Tìm việc JavaScript").orElseThrow().intent().keywords());}
    @Test void cityMustExistAndMatchExactly(){assertEquals("Hà Nội",router.route("Tìm việc Java tại Hà Nội").orElseThrow().filters().location());assertTrue(router.route("Tìm việc Java tại một thành phố bất kỳ").isEmpty());}
    @Test void complexNegationSalaryAndUnknownTermsFallBackToLlm(){for(String q:List.of("Tìm việc Java không PHP","Tìm việc Java lương từ 20 triệu","Tìm việc Java hoặc Python","Tìm việc cho người mới","Tìm việc HackerLang"))assertTrue(router.route(q).isEmpty(),q);}
    @Test void ambiguousCatalogNameIsNeverGuessed(){when(knowledge.catalogTerms()).thenReturn(List.of(new JobiKnowledgeRepository.CatalogTerm(java,"skill","Java"),new JobiKnowledgeRepository.CatalogTerm(marketing,"category","Java")));assertTrue(router.route("Tìm việc Java").isEmpty());}
    @Test void categoryUsesRealIdWithoutInventingEmploymentOrSeniorityEnums(){var d=router.route("Tìm việc Marketing").orElseThrow();assertEquals(marketing,d.filters().categoryId());assertNull(d.filters().employmentType());assertNull(d.filters().workplaceType());assertTrue(d.intent().keywords().isEmpty());}
    @Test void adviceNeedsNoCatalogQueryAndStillRequiresRealLlmResponse(){assertEquals("CV_ADVICE",router.route("Làm thế nào để viết CV rõ ràng?").orElseThrow().intent().intent());verifyNoInteractions(knowledge);}
    @Test void publicCatalogCacheCanBeInvalidated(){router.route("Tìm việc Java");router.route("Tìm việc Java");verify(knowledge,times(1)).catalogTerms();router.invalidate();router.route("Tìm việc Java");verify(knowledge,times(2)).catalogTerms();}
    @Test void explicitFiltersHavePriority(){var resolved=router.route("Tìm việc Java tại Hà Nội").orElseThrow().filters();var e=new Filters(null,null,null,"Đà Nẵng",null,null,null,null,null,List.of(javascript));var result=JobiFastIntentRouter.merge(e,resolved);assertEquals("Đà Nẵng",result.location());assertEquals(List.of(javascript),result.skillIds());}
    @Test void comparisonSelectsOnlyKnownSourceFields(){assertEquals(List.of("title","salary","requirements"),JobiFastIntentRouter.comparisonFields("So sánh mức lương và yêu cầu của các vị trí này"));}
    @Test void uniqueWholeWordAliasUsesActualCatalogNameWithoutHardcodedSkillIds(){when(knowledge.catalogTerms()).thenReturn(List.of(new JobiKnowledgeRepository.CatalogTerm(java,"skill","Lập trình Java"),new JobiKnowledgeRepository.CatalogTerm(javascript,"skill","JavaScript"),new JobiKnowledgeRepository.CatalogTerm(marketing,"category","Marketing và Truyền thông")));assertEquals(List.of("Java"),router.route("Tìm việc Java đang tuyển").orElseThrow().intent().keywords());assertEquals(marketing,router.route("Tìm việc Marketing").orElseThrow().filters().categoryId());}
}
