package com.jobconnect.ai;

import com.jobconnect.ai.JobiDtos.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class JobiSearchRankerTest {
    @Test void titleOutranksMultipleSkillAndRequirementMentionsWithoutRemovingRelevantTesting(){
        var engineer=job("Spring Developer","",null,null,"VND");
        var source=job("QA Engineer","Spring",null,null,"VND");
        var tester=new JobSnapshot(source.id(),source.title(),source.description(),"Spring SQL testing",source.benefits(),source.employmentType(),source.workplaceType(),source.location(),null,null,"VND",source.status(),source.publishedAt(),source.expiresAt(),source.company(),source.categoryId(),source.categoryName(),source.categoryDescription(),List.of(new Skill(UUID.randomUUID(),"Spring","",true)));
        var list=new ArrayList<>(List.of(tester,engineer));list.sort(ranker.order(Filters.empty(),List.of("Spring"),Map.of(tester.id(),9d)));
        assertEquals(engineer.id(),list.get(0).id());
        assertTrue(JobiSearchRanker.relevant(ranker.evidence(tester,Filters.empty(),List.of("Spring"))));
    }
    private final JobiSearchRanker ranker=new JobiSearchRanker();
    @ParameterizedTest
    @CsvSource(delimiter='|',value={"Java Backend|Java|true","JavaScript Developer|Java|false",
            "Lập trình Java tại Đà Nẵng|lap trinh|true","C++17 Engineer|C++|true",".NET Developer|.NET|true",
            "Kỹ năng C#|C#|true","Java (Spring)|Java.*|false"})
    void literalEvidenceRespectsTechnologyBoundariesAndVietnameseAccents(String text,String term,boolean expected){
        assertEquals(expected,JobiSearchRanker.contains(text,term));
    }
    @Test void titleEvidenceOutranksDescriptionAndFusionDoesNotOverrideIt(){
        var direct=job("Java Engineer","Xây dựng dịch vụ",null,null,"VND");
        var incidental=job("Marketing","Phối hợp với nhóm Java",null,null,"VND");
        var list=new ArrayList<>(List.of(incidental,direct));
        list.sort(ranker.order(Filters.empty(),List.of("Java"),Map.of(incidental.id(),1d,direct.id(),0.01d)));
        assertEquals(direct.id(),list.get(0).id());
    }
    @Test void confirmedSalaryIsPreferredAndUnknownSalaryIsNeverCalledVerified(){
        var known=job("Java", "Backend",new BigDecimal("10000000"),new BigDecimal("20000000"),"VND");
        var unknown=job("Java", "Backend",null,null,"VND");
        var filters=new Filters(null,null,null,null,null,null,new BigDecimal("15000000"),null,"VND",List.of());
        assertTrue(ranker.evidence(known,filters,List.of("Java")).salaryVerified());
        assertFalse(ranker.evidence(unknown,filters,List.of("Java")).salaryVerified());
        var order=new ArrayList<>(List.of(unknown,known));order.sort(ranker.order(filters,List.of("Java"),Map.of()));
        assertEquals(known.id(),order.get(0).id());
    }
    @Test void everyMandatoryPredicateIsRecheckedAfterLoadingTheCurrentJob(){
        var job=JobiFixtures.open();
        var wrongLocation=new Filters(null,null,null,"Đà Nẵng",null,null,null,null,null,List.of());
        assertFalse(ranker.matches(job,wrongLocation,null,JobiFixtures.NOW));
        assertFalse(ranker.matches(job,new Filters("Python",null,null,null,null,null,null,null,null,List.of()),null,JobiFixtures.NOW));
        assertFalse(ranker.matches(job,new Filters(null,null,null,null,null,null,null,null,null,List.of(UUID.randomUUID())),null,JobiFixtures.NOW));
        assertTrue(ranker.matches(job,Filters.empty(),null,JobiFixtures.NOW));
    }
    @Test void relativeSalaryRequiresPublishedStrictlyHigherMaximumInTheRightCurrency(){
        var filters=new Filters(null,null,null,null,null,null,null,null,"VND",List.of());var threshold=new BigDecimal("20000000");
        assertFalse(ranker.matches(job("Java","Backend",null,null,"VND"),filters,threshold,JobiFixtures.NOW));
        assertFalse(ranker.matches(job("Java","Backend",null,threshold,"VND"),filters,threshold,JobiFixtures.NOW));
        assertFalse(ranker.matches(job("Java","Backend",null,new BigDecimal("30000000"),"USD"),filters,threshold,JobiFixtures.NOW));
        assertTrue(ranker.matches(job("Java","Backend",null,new BigDecimal("30000000"),"VND"),filters,threshold,JobiFixtures.NOW));
    }
    @Test void combiningMarksAloneAreNotEvidenceAndNoRandomSimilarityThresholdIsUsed(){
        assertFalse(JobiSearchRanker.contains("Java","\u0301"));
        assertTrue(ranker.evidence(JobiFixtures.open(),Filters.empty(),List.of("Java","Kubernetes")).near());
    }
    static JobSnapshot job(String title,String description,BigDecimal min,BigDecimal max,String currency){
        var j=JobiFixtures.open();return new JobSnapshot(UUID.randomUUID(),title,description,j.requirements(),j.benefits(),j.employmentType(),j.workplaceType(),j.location(),min,max,currency,j.status(),j.publishedAt(),j.expiresAt(),j.company(),j.categoryId(),j.categoryName(),j.categoryDescription(),List.of());
    }
}
