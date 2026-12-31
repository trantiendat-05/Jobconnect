package com.jobconnect.auth;
import com.jobconnect.security.AuthenticatedUser;
import com.jobconnect.security.JwtSettings;
import com.jobconnect.user.*;
import com.jobconnect.common.service.DomainException;
import io.jsonwebtoken.Jwts;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.*;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.SimpleMailMessage;

@RestController
@RequestMapping("/api/v1/auth/email-verification")
public class EmailVerificationController {
 private final UserRepository users;private final javax.crypto.SecretKey key;private final org.springframework.core.env.Environment env;
 public EmailVerificationController(UserRepository u,JwtSettings settings,org.springframework.core.env.Environment env){users=u;key=new SecretKeySpec(Base64.getDecoder().decode(settings.getSecretBase64()),"HmacSHA256");this.env=env;}
 @PostMapping("/request") @Transactional public Map<String,String> request(@AuthenticationPrincipal AuthenticatedUser actor){
  User u=users.findByIdForUpdate(actor.getId()).orElseThrow(()->new DomainException(404,"User unavailable"));
  if(u.getEmailVerifiedAt()!=null)return Map.of("message","Email already verified");
  String host=env.getProperty("SMTP_HOST",""),from=env.getProperty("SMTP_FROM","");if(host.isBlank()||from.isBlank())throw new DomainException(503,"Email delivery is not configured");
  String token=Jwts.builder().issuer("jobconnect-email").subject(u.getId().toString()).claim("email",u.getEmail()).claim("version",u.getTokenVersion()).expiration(Date.from(Instant.now().plusSeconds(1800))).signWith(key).compact();
  var sender=new JavaMailSenderImpl();sender.setHost(host);sender.setPort(Integer.parseInt(env.getProperty("SMTP_PORT","587")));sender.setUsername(env.getProperty("SMTP_USERNAME",""));sender.setPassword(env.getProperty("SMTP_PASSWORD",""));
  var props=sender.getJavaMailProperties();props.setProperty("mail.smtp.auth",env.getProperty("SMTP_AUTH","true"));props.setProperty("mail.smtp.starttls.enable",env.getProperty("SMTP_STARTTLS","true"));props.setProperty("mail.smtp.connectiontimeout","10000");props.setProperty("mail.smtp.timeout","10000");props.setProperty("mail.smtp.writetimeout","10000");
  var message=new SimpleMailMessage();message.setFrom(from);message.setTo(u.getEmail());message.setSubject("JobConnect - Email verification");message.setText("Confirm your email (expires in 30 minutes): "+env.getProperty("FRONTEND_URL","http://localhost:5173")+"/verify-email?token="+token);
  try{sender.send(message);}catch(Exception e){throw new DomainException(503,"Email delivery unavailable");}return Map.of("message","Verification email sent");
 }
 public record Confirm(@jakarta.validation.constraints.NotBlank String token){}
 @PostMapping("/confirm") @Transactional public Map<String,String> confirm(@jakarta.validation.Valid @RequestBody Confirm request){
  try{var claims=Jwts.parser().verifyWith(key).requireIssuer("jobconnect-email").build().parseSignedClaims(request.token()).getPayload();User u=users.findByIdForUpdate(UUID.fromString(claims.getSubject())).orElseThrow(()->new DomainException(401,"Invalid verification token"));if(!Boolean.TRUE.equals(u.getActive())||!u.getEmail().equals(claims.get("email",String.class))||!u.getTokenVersion().equals(claims.get("version",Integer.class)))throw new DomainException(401,"Invalid verification token");u.setEmailVerifiedAt(Instant.now());u.setUpdatedAt(Instant.now());return Map.of("message","Email verified");}catch(DomainException e){throw e;}catch(RuntimeException e){throw new DomainException(401,"Invalid or expired verification token");}
 }
}
