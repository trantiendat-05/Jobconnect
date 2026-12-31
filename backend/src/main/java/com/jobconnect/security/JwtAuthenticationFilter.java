package com.jobconnect.security;

import com.jobconnect.user.Role;
import com.jobconnect.user.User;
import com.jobconnect.user.UserRepository;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Map;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private static final Map<String, Short> ROLE_IDS = Map.of(
            "CANDIDATE", (short) 1,
            "EMPLOYER", (short) 2,
            "ADMIN", (short) 3
    );

    private final JwtService jwtService;
    private final UserRepository users;
    private final ApiSecurityErrorHandler errors;

    public JwtAuthenticationFilter(JwtService jwtService, UserRepository users, ApiSecurityErrorHandler errors) {
        this.jwtService = jwtService;
        this.users = users;
        this.errors = errors;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String authorization = request.getHeader("Authorization");
        if (authorization == null || !authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
            chain.doFilter(request, response);
            return;
        }

        String token = authorization.substring(7).trim();
        try {
            if (token.isEmpty()) throw new BadCredentialsException("Bearer token is empty");
            JwtClaims claims = jwtService.parseAccessToken(token);
            User user = users.findByIdWithRole(claims.userId())
                    .orElseThrow(() -> new BadCredentialsException("Token account is unavailable"));
            Role role = user.getRole();
            if (!Boolean.TRUE.equals(user.getActive())
                    || user.getTokenVersion() == null
                    || claims.tokenVersion() != user.getTokenVersion()
                    || !isConsistentRole(claims.role(), role)) {
                throw new BadCredentialsException("Token account state is invalid");
            }
            AuthenticatedUser principal = new AuthenticatedUser(user.getId(), user.getEmail(), role.getCode(), claims.tokenVersion());
            UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(principal, token, principal.getAuthorities());
            SecurityContextHolder.getContext().setAuthentication(authentication);
            chain.doFilter(request, response);
        } catch (JwtException | IllegalArgumentException | BadCredentialsException exception) {
            SecurityContextHolder.clearContext();
            errors.commence(request, response, new BadCredentialsException("Invalid bearer token", exception));
        }
    }

    private boolean isConsistentRole(String tokenRole, Role databaseRole) {
        if (databaseRole == null || databaseRole.getCode() == null || databaseRole.getId() == null) return false;
        Short expectedId = ROLE_IDS.get(databaseRole.getCode());
        return expectedId != null && expectedId.equals(databaseRole.getId()) && databaseRole.getCode().equals(tokenRole);
    }
}
