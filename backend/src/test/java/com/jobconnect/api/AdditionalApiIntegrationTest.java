package com.jobconnect.api;

import com.jobconnect.common.service.DomainException;
import com.jobconnect.notification.NotificationController;
import com.jobconnect.notification.service.NotificationService;
import com.jobconnect.savedjob.SavedJobController;
import com.jobconnect.savedjob.service.SavedJobService;
import com.jobconnect.security.*;
import com.jobconnect.user.Role;
import com.jobconnect.user.User;
import com.jobconnect.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({SavedJobController.class, NotificationController.class})
@Import({SecurityConfiguration.class, JwtSecurityConfiguration.class, JwtService.class, JwtAuthenticationFilter.class, ApiSecurityErrorHandler.class})
@TestPropertySource(properties = "jobconnect.jwt.secret-base64=am9iY29ubmVjdC1hZGRpdGlvbmFsLWFwaS10ZXN0LWtleS1tYXRlcmlhbA==")
class AdditionalApiIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired JwtService jwt;
    @MockitoBean UserRepository users;
    @MockitoBean SavedJobService savedJobs;
    @MockitoBean NotificationService notifications;
    UUID userId;

    @BeforeEach void init() { userId=UUID.randomUUID(); }

    @Test void savedJobsRequiresCandidateAuthentication() throws Exception {
        mvc.perform(get("/api/v1/candidates/me/saved-jobs")).andExpect(status().isUnauthorized());
    }

    @Test void candidateCanListOnlyTheirSavedJobs() throws Exception {
        when(users.findByIdWithRole(userId)).thenReturn(Optional.of(user("CANDIDATE", (short)1)));
        when(savedJobs.list(userId)).thenReturn(List.of());
        mvc.perform(get("/api/v1/candidates/me/saved-jobs").header("Authorization",bearer("CANDIDATE"))).andExpect(status().isOk());
    }

    @Test void notificationNotOwnedByCallerIsNotFound() throws Exception {
        UUID notificationId=UUID.randomUUID();
        when(users.findByIdWithRole(userId)).thenReturn(Optional.of(user("CANDIDATE", (short)1)));
        when(notifications.get(userId,notificationId)).thenThrow(new DomainException(404,"Notification không tồn tại"));
        mvc.perform(get("/api/v1/notifications/"+notificationId).header("Authorization",bearer("CANDIDATE"))).andExpect(status().isNotFound());
    }

    @Test void employerCannotCallCandidateSavedJobsApi() throws Exception {
        when(users.findByIdWithRole(userId)).thenReturn(Optional.of(user("EMPLOYER", (short)2)));
        mvc.perform(put("/api/v1/candidates/me/saved-jobs/"+UUID.randomUUID()).header("Authorization",bearer("EMPLOYER"))).andExpect(status().isForbidden());
    }

    private String bearer(String role){return "Bearer "+jwt.createAccessToken(userId,role,0);}
    private User user(String code,short id){Role role=new Role();role.setId(id);role.setCode(code);User user=new User();user.setId(userId);user.setRole(role);user.setEmail("test@example.test");user.setActive(true);user.setTokenVersion(0);return user;}
}
