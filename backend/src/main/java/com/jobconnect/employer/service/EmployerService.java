package com.jobconnect.employer.service;

import com.jobconnect.common.service.DomainException;
import com.jobconnect.employer.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.UUID;

@Service
public class EmployerService {
    private final EmployerProfileRepository profiles;
    public EmployerService(EmployerProfileRepository profiles) { this.profiles = profiles; }
    @Transactional(readOnly = true) public EmployerProfile getProfile(UUID userId) { return profile(userId); }
    @Transactional public EmployerProfile updateProfile(UUID userId, String fullName, String phone, String jobTitle) {
        EmployerProfile p = profile(userId); if (fullName == null || fullName.isBlank()) throw new DomainException(400, "Họ tên không hợp lệ");
        p.setFullName(fullName); p.setPhone(phone); p.setJobTitle(jobTitle); p.setUpdatedAt(Instant.now()); return p;
    }
    private EmployerProfile profile(UUID userId) { return profiles.findByUser_Id(userId).orElseThrow(() -> new DomainException(404, "Hồ sơ Employer không tồn tại")); }
}
