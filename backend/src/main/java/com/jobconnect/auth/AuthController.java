package com.jobconnect.auth;

import com.jobconnect.auth.service.AuthService;
import com.jobconnect.auth.service.AuthTokenService;
import com.jobconnect.security.AuthenticatedUser;
import com.jobconnect.user.User;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.InetAddress;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private final AuthService authService;
    private final AuthTokenService tokenService;

    public AuthController(AuthService authService, AuthTokenService tokenService) {
        this.authService = authService;
        this.tokenService = tokenService;
    }

    @PostMapping("/register/candidate")
    public ResponseEntity<RegisteredUser> registerCandidate(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(RegisteredUser.from(
                authService.registerCandidate(request.email(), request.password(), request.fullName())));
    }

    @PostMapping("/register/employer")
    public ResponseEntity<RegisteredUser> registerEmployer(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(RegisteredUser.from(
                authService.registerEmployer(request.email(), request.password(), request.fullName())));
    }

    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        return TokenResponse.from(tokenService.login(request.email(), request.password(), userAgent(httpRequest), ipAddress(httpRequest)));
    }

    @PostMapping("/refresh")
    public TokenResponse refresh(@Valid @RequestBody RefreshRequest request, HttpServletRequest httpRequest) {
        return TokenResponse.from(tokenService.refresh(request.refreshToken(), userAgent(httpRequest), ipAddress(httpRequest)));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@AuthenticationPrincipal AuthenticatedUser principal,
                                       @Valid @RequestBody RefreshRequest request) {
        tokenService.logout(request.refreshToken(), principal.getId());
        return ResponseEntity.noContent().build();
    }

    private static String userAgent(HttpServletRequest request) {
        String value = request.getHeader("User-Agent");
        return value == null ? null : value.substring(0, Math.min(value.length(), 500));
    }

    private static InetAddress ipAddress(HttpServletRequest request) {
        try {
            String address = request.getRemoteAddr();
            return address == null || address.isBlank() ? null : InetAddress.getByName(address);
        } catch (java.net.UnknownHostException exception) {
            return null;
        }
    }

    public record RegisterRequest(@NotBlank @Email @jakarta.validation.constraints.Size(max=320) String email, @NotBlank String password, @NotBlank @jakarta.validation.constraints.Size(max=150) String fullName) { }
    public record LoginRequest(@NotBlank @Email String email, @NotBlank String password) { }
    public record RefreshRequest(@NotBlank String refreshToken) { }
    public record RegisteredUser(java.util.UUID id, String email, String role) {
        static RegisteredUser from(User user) { return new RegisteredUser(user.getId(), user.getEmail(), user.getRole().getCode()); }
    }
    public record TokenResponse(String accessToken, String tokenType, long expiresIn, String refreshToken,
                                java.util.UUID userId, String role) {
        static TokenResponse from(AuthTokenService.TokenPair pair) {
            return new TokenResponse(pair.accessToken(), "Bearer", pair.expiresIn(), pair.refreshToken(), pair.userId(), pair.role());
        }
    }
}
