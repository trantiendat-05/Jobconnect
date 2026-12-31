package com.jobconnect.user;

import com.jobconnect.security.AuthenticatedUser;
import com.jobconnect.user.service.UserService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/users")
public class UserController {
    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @org.springframework.web.bind.annotation.PatchMapping("/me/account")
    public UserResponse email(@AuthenticationPrincipal AuthenticatedUser principal, @jakarta.validation.Valid @org.springframework.web.bind.annotation.RequestBody EmailRequest request) { return UserResponse.from(userService.changeEmail(principal.getId(), request.email())); }
    @org.springframework.web.bind.annotation.PostMapping("/me/password")
    public org.springframework.http.ResponseEntity<Void> password(@AuthenticationPrincipal AuthenticatedUser principal, @jakarta.validation.Valid @org.springframework.web.bind.annotation.RequestBody PasswordRequest request) { userService.changePassword(principal.getId(), request.currentPassword(),request.newPassword()); return org.springframework.http.ResponseEntity.noContent().build(); }
    public record EmailRequest(@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Email @jakarta.validation.constraints.Size(max=320) String email) {}
    public record PasswordRequest(@jakarta.validation.constraints.NotBlank String currentPassword, @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max=72) String newPassword) {}
    @GetMapping("/me")
    public UserResponse me(@AuthenticationPrincipal AuthenticatedUser principal) {
        return UserResponse.from(userService.getMe(principal.getId()));
    }

    public record UserResponse(UUID id, String email, String role, boolean active,
                               Instant emailVerifiedAt, Instant createdAt) {
        static UserResponse from(User user) {
            return new UserResponse(user.getId(), user.getEmail(), user.getRole().getCode(),
                    Boolean.TRUE.equals(user.getActive()), user.getEmailVerifiedAt(), user.getCreatedAt());
        }
    }
}
