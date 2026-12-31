package com.jobconnect.security;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public final class AuthenticatedUser implements UserDetails {
    private final UUID id;
    private final String email;
    private final String role;
    private final int tokenVersion;

    public AuthenticatedUser(UUID id, String email, String role, int tokenVersion) {
        this.id = id;
        this.email = email;
        this.role = role;
        this.tokenVersion = tokenVersion;
    }

    public UUID getId() { return id; }
    public String getRole() { return role; }
    public int getTokenVersion() { return tokenVersion; }
    @Override public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role));
    }
    @Override public String getPassword() { return ""; }
    @Override public String getUsername() { return email; }
    @Override public boolean isAccountNonExpired() { return true; }
    @Override public boolean isAccountNonLocked() { return true; }
    @Override public boolean isCredentialsNonExpired() { return true; }
    @Override public boolean isEnabled() { return true; }
}
