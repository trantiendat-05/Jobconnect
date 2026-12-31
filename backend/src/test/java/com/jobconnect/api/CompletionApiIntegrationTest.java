package com.jobconnect.api;
import com.jobconnect.common.api.PublicCatalogController;
import com.jobconnect.category.service.CategoryService;
import com.jobconnect.skill.service.SkillService;
import com.jobconnect.company.CompanyRepository;
import com.jobconnect.user.*;
import com.jobconnect.user.service.UserService;
import com.jobconnect.security.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.data.domain.Page;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@WebMvcTest({PublicCatalogController.class,UserController.class})
@Import({SecurityConfiguration.class,JwtSecurityConfiguration.class,JwtService.class,JwtAuthenticationFilter.class,ApiSecurityErrorHandler.class})
@TestPropertySource(properties="jobconnect.jwt.secret-base64=am9iY29ubmVjdC1hZGRpdGlvbmFsLWFwaS10ZXN0LWtleS1tYXRlcmlhbA==")
class CompletionApiIntegrationTest {
 @Autowired MockMvc mvc;@Autowired JwtService jwt;
 @MockitoBean CategoryService categories;@MockitoBean SkillService skills;@MockitoBean CompanyRepository companies;@MockitoBean UserRepository users;@MockitoBean UserService service;
 @Test void publicCompaniesHavePaging() throws Exception {when(companies.findAll(any(org.springframework.data.domain.Pageable.class))).thenReturn(Page.empty());mvc.perform(get("/api/v1/companies")).andExpect(status().isOk()).andExpect(jsonPath("content").isArray()).andExpect(jsonPath("totalElements").value(0));}
 @Test void publicCategoriesAccessibleWithoutLogin() throws Exception {when(categories.listActive()).thenReturn(List.of());mvc.perform(get("/api/v1/categories")).andExpect(status().isOk());}
 @Test void publicSkillsAccessibleWithoutLogin() throws Exception {when(skills.listActive()).thenReturn(List.of());mvc.perform(get("/api/v1/skills?q=java")).andExpect(status().isOk());}
 @Test void accountUpdateRequiresLogin() throws Exception {mvc.perform(patch("/api/v1/users/me/account").contentType("application/json").content("{\"email\":\"a@example.com\"}")).andExpect(status().isUnauthorized());}
 User account(UUID id){var r=new Role();r.setId((short)1);r.setCode("CANDIDATE");var u=new User();u.setId(id);u.setEmail("a@example.com");u.setRole(r);return u;}
 @Test void accountEmailUpdateUsesAuthenticatedId() throws Exception {UUID id=UUID.randomUUID();User u=account(id);when(users.findByIdWithRole(id)).thenReturn(Optional.of(u));when(service.changeEmail(id,"new@example.com")).thenReturn(u);mvc.perform(patch("/api/v1/users/me/account").header("Authorization","Bearer "+jwt.createAccessToken(id,"CANDIDATE",0)).contentType("application/json").content("{\"email\":\"new@example.com\",\"role\":\"ADMIN\"}")).andExpect(status().isOk()).andExpect(jsonPath("role").value("CANDIDATE")).andExpect(jsonPath("passwordHash").doesNotExist());verify(service).changeEmail(id,"new@example.com");}
 @Test void badEmailReturns400() throws Exception {UUID id=UUID.randomUUID();when(users.findByIdWithRole(id)).thenReturn(Optional.of(account(id)));mvc.perform(patch("/api/v1/users/me/account").header("Authorization","Bearer "+jwt.createAccessToken(id,"CANDIDATE",0)).contentType("application/json").content("{\"email\":\"invalid\"}")).andExpect(status().isBadRequest());verifyNoInteractions(service);}
}
