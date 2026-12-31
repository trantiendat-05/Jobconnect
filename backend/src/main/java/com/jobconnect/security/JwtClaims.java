package com.jobconnect.security;

import java.util.UUID;

public record JwtClaims(UUID userId, String role, int tokenVersion) { }
