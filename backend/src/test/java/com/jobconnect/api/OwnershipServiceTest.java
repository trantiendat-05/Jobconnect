package com.jobconnect.api;

import com.jobconnect.category.CategoryRepository;
import com.jobconnect.common.service.DomainException;
import com.jobconnect.company.CompanyRepository;
import com.jobconnect.company.service.CompanyService;
import com.jobconnect.job.JobRepository;
import com.jobconnect.job.service.JobService;
import com.jobconnect.skill.SkillRepository;
import com.jobconnect.user.Role;
import com.jobconnect.user.User;
import com.jobconnect.user.UserRepository;
import com.jobconnect.job.JobSkillRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OwnershipServiceTest {
    @Test
    void companyLookupIsAlwaysScopedToAuthenticatedEmployer() {
        UUID employerId = UUID.randomUUID();
        UserRepository users = mock(UserRepository.class);
        CompanyRepository companies = mock(CompanyRepository.class);
        when(users.findById(employerId)).thenReturn(Optional.of(user(employerId, "EMPLOYER")));
        when(companies.findByOwner_Id(employerId)).thenReturn(Optional.empty());
        CompanyService service = new CompanyService(companies, users);

        DomainException exception = assertThrows(DomainException.class, () -> service.getMine(employerId));

        assertEquals(404, exception.getStatus());
        verify(companies).findByOwner_Id(employerId);
    }

    @Test
    void employerCannotReadAnotherOwnersJob() {
        UUID employerId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        UserRepository users = mock(UserRepository.class);
        JobRepository jobs = mock(JobRepository.class);
        CompanyRepository companies = mock(CompanyRepository.class);
        when(users.findById(employerId)).thenReturn(Optional.of(user(employerId, "EMPLOYER")));
        when(jobs.findByIdAndCompany_Owner_Id(jobId, employerId)).thenReturn(Optional.empty());
        JobService service = new JobService(jobs, companies, users, mock(CategoryRepository.class),
                mock(SkillRepository.class), mock(JobSkillRepository.class));

        DomainException exception = assertThrows(DomainException.class, () -> service.getMine(employerId, jobId));

        assertEquals(404, exception.getStatus());
        verify(jobs).findByIdAndCompany_Owner_Id(jobId, employerId);
    }

    private static User user(UUID id, String roleCode) {
        Role role = new Role();
        role.setId("EMPLOYER".equals(roleCode) ? (short) 2 : (short) 1);
        role.setCode(roleCode);
        User user = new User();
        user.setId(id);
        user.setRole(role);
        user.setActive(true);
        user.setTokenVersion(0);
        return user;
    }
}
