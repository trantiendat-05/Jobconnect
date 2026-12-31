package com.jobconnect.ai;

import com.jobconnect.ai.JobiDtos.*;
import com.jobconnect.common.service.DomainException;
import com.jobconnect.security.*;
import com.jobconnect.user.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import java.time.Instant;
import java.util.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(JobiController.class)
@Import({SecurityConfiguration.class,JwtSecurityConfiguration.class,JwtService.class,JwtAuthenticationFilter.class,ApiSecurityErrorHandler.class,JobiApiErrors.class})
@TestPropertySource(properties={"jobconnect.ai.enabled=true","jobconnect.jwt.secret-base64=am9iY29ubmVjdC1idXNpbmVzcy1hcGktdGVzdC1rZXktbWF0ZXJpYWwtMzI=","jobconnect.jwt.access-token-ttl-seconds=600","jobconnect.jwt.refresh-token-ttl-seconds=3600"})
class JobiApiIntegrationTest {
    @Autowired MockMvc mvc;@Autowired JwtService jwt;
    @MockitoBean UserRepository users;@MockitoBean JobiChatService chat;
    private final UUID userId=UUID.randomUUID();
    private String token(String code){
        var role=new Role();role.setCode(code);role.setId((short)(code.equals("CANDIDATE")?1:code.equals("EMPLOYER")?2:3));
        var user=new User();user.setId(userId);user.setRole(role);user.setActive(true);user.setTokenVersion(0);user.setEmail("fixture@unit.test");when(users.findByIdWithRole(userId)).thenReturn(Optional.of(user));return "Bearer "+jwt.createAccessToken(userId,code,0);
    }
    @Test void guestCannotUseChat()throws Exception{mvc.perform(get("/api/v1/ai/conversations")).andExpect(status().isUnauthorized());verifyNoInteractions(chat);}
    @ParameterizedTest @ValueSource(strings={"EMPLOYER","ADMIN"}) void otherRolesCannotUseChat(String role)throws Exception{mvc.perform(get("/api/v1/ai/conversations").header("Authorization",token(role))).andExpect(status().isForbidden());verifyNoInteractions(chat);}
    @Test void candidateCreatesConversationWithoutChoosingOwner()throws Exception{
        when(chat.create(any())).thenReturn(new Conversation(UUID.randomUUID(),"Hội thoại",Instant.now(),Instant.now()));
        mvc.perform(post("/api/v1/ai/conversations").header("Authorization",token("CANDIDATE"))).andExpect(status().isCreated()).andExpect(jsonPath("$.title").value("Hội thoại")).andExpect(jsonPath("$.passwordHash").doesNotExist());
    }
    @Test void invalidQuestionReturns400BeforeCallingService()throws Exception{
        mvc.perform(post("/api/v1/ai/conversations/"+UUID.randomUUID()+"/messages").header("Authorization",token("CANDIDATE")).contentType("application/json").content("{\"content\":\" \"}"))
                .andExpect(status().isBadRequest());verifyNoInteractions(chat);
    }
    @Test void foreignConversationIs404()throws Exception{
        doThrow(new DomainException(404,"Không tìm thấy cuộc trò chuyện.")).when(chat).delete(any(),any());
        mvc.perform(delete("/api/v1/ai/conversations/"+UUID.randomUUID()).header("Authorization",token("CANDIDATE"))).andExpect(status().isNotFound());
    }
    @Test void quotaReturns429AndRetryAfter()throws Exception{
        when(chat.send(any(),any(),any())).thenThrow(new DomainException(429,"Giới hạn API miễn phí"));
        mvc.perform(post("/api/v1/ai/conversations/"+UUID.randomUUID()+"/messages").header("Authorization",token("CANDIDATE")).contentType("application/json")
                        .content("{\"clientRequestId\":\""+UUID.randomUUID()+"\",\"content\":\"Tìm việc Java\"}"))
                .andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After","60"));
    }
    @Test void concurrentConversationConflictReturns409()throws Exception{
        when(chat.send(any(),any(),any())).thenThrow(new DomainException(409,"Đang xử lý"));
        mvc.perform(post("/api/v1/ai/conversations/"+UUID.randomUUID()+"/messages").header("Authorization",token("CANDIDATE")).contentType("application/json")
                        .content("{\"clientRequestId\":\""+UUID.randomUUID()+"\",\"content\":\"Tìm việc Java\"}"))
                .andExpect(status().isConflict());
    }
    @Test void revokedJwtIs401BeforeController()throws Exception{
        String old=token("CANDIDATE");var changed=users.findByIdWithRole(userId).orElseThrow();changed.setTokenVersion(1);
        mvc.perform(get("/api/v1/ai/conversations").header("Authorization",old)).andExpect(status().isUnauthorized());verifyNoInteractions(chat);
    }
}
