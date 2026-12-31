package com.jobconnect.resume;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.UUID;
import static org.mockito.Mockito.*;
class ResumeReconciliationTest {
 @Test void removesOnlyOldUnreferencedManagedFiles() throws Exception {var storage=mock(SupabaseResumeStorage.class);var repo=mock(ResumeRepository.class);String old=UUID.randomUUID().toString(),live=UUID.randomUUID().toString(),young=UUID.randomUUID().toString();String date=Instant.now().minusSeconds(172800).toString();when(storage.list(0)).thenReturn(new ObjectMapper().readTree("[{\"name\":\""+old+"\",\"created_at\":\""+date+"\"},{\"name\":\""+live+"\",\"created_at\":\""+date+"\"},{\"name\":\""+young+"\",\"created_at\":\""+Instant.now()+"\"}]"));when(repo.existsByStorageKey("jobconnect/"+live)).thenReturn(true);new ResumeReconciliation(storage,repo).reconcile();verify(storage).delete("jobconnect/"+old);verify(storage,never()).delete("jobconnect/"+live);verify(storage,never()).delete("jobconnect/"+young);}
 @Test void retriesOnNextScanAfterFailure() throws Exception {var storage=mock(SupabaseResumeStorage.class);var repo=mock(ResumeRepository.class);String key=UUID.randomUUID().toString();when(storage.list(0)).thenReturn(new ObjectMapper().readTree("[{\"name\":\""+key+"\",\"created_at\":\"2000-01-01T00:00:00Z\"}]"));doThrow(new RuntimeException()).doNothing().when(storage).delete("jobconnect/"+key);var job=new ResumeReconciliation(storage,repo);job.reconcile();job.reconcile();verify(storage,times(2)).delete("jobconnect/"+key);}
}
