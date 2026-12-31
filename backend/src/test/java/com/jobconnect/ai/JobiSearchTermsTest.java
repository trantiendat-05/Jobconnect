package com.jobconnect.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobconnect.ai.JobiDtos.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.time.*;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JobiSearchTermsTest {
    @org.junit.jupiter.api.Test void noExperienceRemainsOneConstraintAndCanBeCleared(){
        assertEquals(List.of("kế","toán","không yêu cầu kinh nghiệm"),JobiSearchTerms.words("kế toán không yêu cầu kinh nghiệm"));
        assertEquals("kế toán",JobiSearchTerms.withoutExperience("kế toán không yêu cầu kinh nghiệm"));
    }
    private final JobiRagService rag=new JobiRagService(mock(JobiKnowledgeRepository.class),new JobiDocumentBuilder(new ObjectMapper()),mock(JobiIndexRepository.class),mock(JobiProviderGateway.class),new JobiAiProperties(),Clock.fixed(JobiFixtures.NOW,ZoneOffset.UTC));
    private Intent intent(String employment,boolean followUp){return new Intent("JOB_SEARCH","Java",List.of("Java"),null,null,null,List.of(),null,employment,null,null,null,followUp);}
    @ParameterizedTest @ValueSource(strings={"FRESHER","INTERN","JUNIOR","SENIOR","Middle","Lead"})
    void experienceCannotBecomeAnImpossibleEmploymentType(String value){var filters=rag.filters(null,intent(value,false),Filters.empty());assertNull(filters.employmentType());assertEquals(JobiSearchTerms.experience(value),filters.q());}
    @Test void realEmploymentAndWorkplaceFormattingIsCanonicalized(){assertEquals("FULL_TIME",JobiSearchTerms.employment("full-time"));assertEquals("PART_TIME",JobiSearchTerms.employment("Bán thời gian"));assertEquals("CONTRACT",JobiSearchTerms.employment("Hợp đồng"));assertEquals("REMOTE",JobiSearchTerms.workplace("Remote"));assertEquals("ONSITE",JobiSearchTerms.workplace("on-site"));assertEquals("CUSTOM_EXISTING_TYPE",JobiSearchTerms.employment("CUSTOM_EXISTING_TYPE"));}
    @Test void explicitQueryIsRetainedTogetherWithExperience(){var filters=rag.filters(new Filters("Java",null,null,null,null,null,null,null,null,List.of()),intent("FRESHER",false),Filters.empty());assertEquals("Java Fresher",filters.q());assertNull(filters.employmentType());assertEquals(List.of("Java","Fresher"),JobiSearchTerms.words(filters.q()));}
    @Test void legacyConversationFiltersAreRepairedOnlyForActualFollowUp(){var old=new Filters("Java",null,null,null,"FRESHER",null,null,null,null,List.of());assertEquals("Java Fresher",rag.filters(null,intent(null,true),old).q());assertNull(rag.filters(null,intent(null,false),old).q());}
    @Test void experienceTextHasVietnameseAliasesWithoutNewDatabaseEnums(){assertEquals("Intern",JobiSearchTerms.experience("Thực tập sinh"));assertTrue(JobiSearchTerms.alternatives("Intern").contains("thực tập"));assertTrue(JobiSearchTerms.alternatives("Fresher").contains("mới ra trường"));assertNull(JobiSearchTerms.experience("FULL_TIME"));}
    @Test void onlyExplicitPositionWordsCanFallBackFromTheSkillCatalog(){assertEquals("Backend",JobiSearchTerms.positionKeyword("Back-end"));assertEquals("Frontend",JobiSearchTerms.positionKeyword("Front end"));assertEquals("Fullstack",JobiSearchTerms.positionKeyword("Full-stack"));assertNull(JobiSearchTerms.positionKeyword("UnknownSkill"));assertNull(JobiSearchTerms.positionKeyword("BackendSuper"));}
}
