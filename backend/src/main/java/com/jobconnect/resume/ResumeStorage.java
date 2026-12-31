package com.jobconnect.resume;

import java.io.InputStream;

/** Provider boundary for private resume objects. Implementations must use opaque storage keys. */
public interface ResumeStorage {
    default void requireAvailable() { }
    default void requireWritable() { requireAvailable(); }
    StoredObject store(InputStream input, String originalFilename, String contentType, long size);
    InputStream open(String storageKey);
    void delete(String storageKey);

    record StoredObject(String storageKey, long size) { }
}
