package com.jobconnect.api;
import org.junit.jupiter.api.Test;
import com.jobconnect.user.*;
import com.jobconnect.user.service.UserService;
import com.jobconnect.security.RefreshTokenRepository;
import com.jobconnect.job.*;
import com.jobconnect.job.service.JobService;
import com.jobconnect.company.*;
import com.jobconnect.category.*;
import com.jobconnect.skill.*;
import com.jobconnect.common.service.DomainException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import java.util.*;
import java.time.Instant;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class CompletionServiceTest {
 User user(UUID id,String code){var r=new Role();r.setId((short)(code.equals("ADMIN")?3:2));r.setCode(code);var u=new User();u.setId(id);u.setRole(r);u.setActive(true);u.setTokenVersion(0);return u;}
 @Test void omittedSkillsPreservedDuringJobUpdate(){var jobs=mock(JobRepository.class);var companies=mock(CompanyRepository.class);var users=mock(UserRepository.class);var categories=mock(CategoryRepository.class);var skills=mock(SkillRepository.class);var links=mock(JobSkillRepository.class);UUID owner=UUID.randomUUID(),id=UUID.randomUUID(),categoryId=UUID.randomUUID();var employer=user(owner,"EMPLOYER");var c=new Company();c.setOwner(employer);var job=new Job();job.setId(id);job.setStatus("OPEN");job.setCompany(c);var cat=new Category();cat.setActive(true);when(users.findById(owner)).thenReturn(Optional.of(employer));when(jobs.findByIdForUpdate(id)).thenReturn(Optional.of(job));when(categories.findById(categoryId)).thenReturn(Optional.of(cat));new JobService(jobs,companies,users,categories,skills,links).update(owner,id,categoryId,"Engineer","Description",null,null,"FULL_TIME","REMOTE",null,null,null,null,Instant.now().plusSeconds(3600),null);verifyNoInteractions(links,skills);}
 @Test void lockingRevokesTokensAndUnlockDoesNotResetVersion(){var users=mock(UserRepository.class);var tokens=mock(RefreshTokenRepository.class);UUID admin=UUID.randomUUID(),target=UUID.randomUUID();var u=user(target,"EMPLOYER");when(users.findById(admin)).thenReturn(Optional.of(user(admin,"ADMIN")));when(users.findByIdForUpdate(target)).thenReturn(Optional.of(u));var service=new UserService(users,tokens,new BCryptPasswordEncoder());service.setAccountActive(admin,target,false);assertEquals(1,u.getTokenVersion());service.setAccountActive(admin,target,false);assertEquals(1,u.getTokenVersion());service.setAccountActive(admin,target,true);assertTrue(u.getActive());assertEquals(1,u.getTokenVersion());verify(tokens,times(1)).revokeAllActiveByUserId(eq(target),any());}
 @Test void passwordIsReencodedAndCurrentPasswordRequired(){var users=mock(UserRepository.class);var encoder=new BCryptPasswordEncoder();UUID id=UUID.randomUUID();var u=user(id,"EMPLOYER");u.setPasswordHash(encoder.encode("old-password"));when(users.findByIdForUpdate(id)).thenReturn(Optional.of(u));var service=new UserService(users,mock(RefreshTokenRepository.class),encoder);assertThrows(DomainException.class,()->service.changePassword(id,"wrong","new-password"));service.changePassword(id,"old-password","new-password");assertTrue(encoder.matches("new-password",u.getPasswordHash()));assertFalse(encoder.matches("old-password",u.getPasswordHash()));}
 @Test void emailChangeClearsVerificationAndNormalizes(){var users=mock(UserRepository.class);UUID id=UUID.randomUUID();var u=user(id,"EMPLOYER");u.setEmailVerifiedAt(Instant.now());when(users.findByIdForUpdate(id)).thenReturn(Optional.of(u));new UserService(users,mock(RefreshTokenRepository.class),new BCryptPasswordEncoder()).changeEmail(id," USER@example.com ");assertEquals("user@example.com",u.getEmail());assertNull(u.getEmailVerifiedAt());}
}
