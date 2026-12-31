package com.jobconnect.auth;
import com.jobconnect.security.*;
import com.jobconnect.user.*;
import com.jobconnect.common.service.DomainException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import java.util.*;
import io.jsonwebtoken.Jwts;
import javax.crypto.spec.SecretKeySpec;
import java.time.Instant;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class EmailVerificationTest {
 String secret=Base64.getEncoder().encodeToString(new byte[32]);
 EmailVerificationController controller(UserRepository repo){var settings=new JwtSettings();settings.setSecretBase64(secret);return new EmailVerificationController(repo,settings,new MockEnvironment());}
 @Test void missingSmtpReturns503(){var users=mock(UserRepository.class);UUID id=UUID.randomUUID();when(users.findByIdForUpdate(id)).thenReturn(Optional.of(new User()));var ex=assertThrows(DomainException.class,()->controller(users).request(new AuthenticatedUser(id,"a@example.com","CANDIDATE",0)));assertEquals(503,ex.getStatus());}
 @Test void invalidTokenCannotVerifyEmail(){var users=mock(UserRepository.class);assertEquals(401,assertThrows(DomainException.class,()->controller(users).confirm(new EmailVerificationController.Confirm("invalid"))).getStatus());verifyNoInteractions(users);}
 @Test void validTokenVerifiesMatchingActiveAccount(){var users=mock(UserRepository.class);UUID id=UUID.randomUUID();User u=new User();u.setEmail("a@example.com");when(users.findByIdForUpdate(id)).thenReturn(Optional.of(u));String token=Jwts.builder().issuer("jobconnect-email").subject(id.toString()).claim("email",u.getEmail()).claim("version",0).expiration(Date.from(Instant.now().plusSeconds(60))).signWith(new SecretKeySpec(Base64.getDecoder().decode(secret),"HmacSHA256")).compact();controller(users).confirm(new EmailVerificationController.Confirm(token));assertNotNull(u.getEmailVerifiedAt());}
 @Test void accessTokenIsNotAnEmailToken(){String token=Jwts.builder().issuer("jobconnect").subject(UUID.randomUUID().toString()).signWith(new SecretKeySpec(Base64.getDecoder().decode(secret),"HmacSHA256")).compact();assertThrows(DomainException.class,()->controller(mock(UserRepository.class)).confirm(new EmailVerificationController.Confirm(token)));}
}
