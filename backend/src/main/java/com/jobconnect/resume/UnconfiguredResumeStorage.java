package com.jobconnect.resume;

import com.jobconnect.common.service.DomainException;
import org.springframework.stereotype.Component;

import java.io.InputStream;

@Component
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name="jobconnect.storage.enabled",havingValue="false",matchIfMissing=true)
public class UnconfiguredResumeStorage implements ResumeStorage {
    @Override public void requireAvailable() { throw unavailable(); }
    private DomainException unavailable() {
        return new DomainException(503, "Resume storage chưa được cấu hình; chưa nhận hoặc xóa file.");
    }

    @Override public StoredObject store(InputStream input, String originalFilename, String contentType, long size) { throw unavailable(); }
    @Override public InputStream open(String storageKey) { throw unavailable(); }
    @Override public void delete(String storageKey) { throw unavailable(); }
}
