package com.jobconnect.resume;
import com.jobconnect.common.service.DomainException;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.http.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;
class SupabaseResumeStorageTest {
 @Test void projectAndApiUrlsResolveToSameStorageEndpoint(){String expected="https://example.supabase.co/storage/v1";assertEquals(expected,SupabaseResumeStorage.apiBaseUrl("https://example.supabase.co"));assertEquals(expected,SupabaseResumeStorage.apiBaseUrl("https://example.supabase.co/rest/v1/"));assertEquals(expected,SupabaseResumeStorage.apiBaseUrl("https://example.supabase.co/storage/v1"));}
 @Test void uploadsOnlyToPrivateBucketAndReturnsOpaqueKey(){var builder=RestClient.builder();var server=MockRestServiceServer.bindTo(builder).build();server.expect(requestTo("/bucket/resumes")).andRespond(withSuccess("{\"public\":false}",MediaType.APPLICATION_JSON));server.expect(request->{assertTrue(request.getURI().getPath().startsWith("/object/resumes/jobconnect/"));assertEquals(HttpMethod.POST,request.getMethod());}).andRespond(withSuccess("{}",MediaType.APPLICATION_JSON));var adapter=new SupabaseResumeStorage(builder.build());org.springframework.test.util.ReflectionTestUtils.setField(adapter,"reconciliationEnabled",true);byte[] pdf="%PDF-1.7".getBytes();var stored=adapter.store(new ByteArrayInputStream(pdf),"a.pdf","application/pdf",pdf.length);assertTrue(stored.storageKey().matches("jobconnect/[a-f0-9-]{36}"));assertEquals(pdf.length,stored.size());server.verify();}
 @Test void deletionUsesOnlyRequestedObjectKey(){var builder=RestClient.builder();var server=MockRestServiceServer.bindTo(builder).build();String key="jobconnect/"+java.util.UUID.randomUUID();server.expect(requestTo("/bucket/resumes")).andRespond(withSuccess("{\"public\":false}",MediaType.APPLICATION_JSON));server.expect(requestTo("/object/resumes")).andExpect(method(HttpMethod.DELETE)).andExpect(content().json("{\"prefixes\":[\""+key+"\"]}")).andRespond(withSuccess("[]",MediaType.APPLICATION_JSON));new SupabaseResumeStorage(builder.build()).delete(key);server.verify();}
 @Test void rejectsSpoofedPdf(){assertThrows(DomainException.class,()->SupabaseResumeStorage.validate("bad".getBytes(),"a.pdf","application/pdf",3));}
 @Test void acceptsPdfSignature(){byte[] b="%PDF-1.7".getBytes();assertDoesNotThrow(()->SupabaseResumeStorage.validate(b,"a.pdf","application/pdf",b.length));}
 @Test void rejectsWrongMime(){byte[] b="%PDF-1.7".getBytes();assertThrows(DomainException.class,()->SupabaseResumeStorage.validate(b,"a.pdf","text/plain",b.length));}
 @Test void rejectsOversize(){assertThrows(DomainException.class,()->SupabaseResumeStorage.validate(new byte[SupabaseResumeStorage.MAX_BYTES+1],"a.pdf","application/pdf",SupabaseResumeStorage.MAX_BYTES+1));}
 @Test void refusesPublicBucket(){var b=RestClient.builder();var mock=MockRestServiceServer.bindTo(b).build();mock.expect(requestTo("/bucket/resumes")).andRespond(withSuccess("{\"public\":true}",MediaType.APPLICATION_JSON));assertEquals(503,assertThrows(DomainException.class,()->new SupabaseResumeStorage(b.build()).requireAvailable()).getStatus());mock.verify();}
 @Test void downloadsPrivateFile(){var b=RestClient.builder();var mock=MockRestServiceServer.bindTo(b).build();String key="jobconnect/"+java.util.UUID.randomUUID();mock.expect(requestTo("/bucket/resumes")).andRespond(withSuccess("{\"public\":false}",MediaType.APPLICATION_JSON));mock.expect(requestTo("/object/authenticated/resumes/"+key)).andRespond(withSuccess("%PDF-1.7",MediaType.APPLICATION_PDF));assertDoesNotThrow(()->{try(var input=new SupabaseResumeStorage(b.build()).open(key)){assertEquals("%PDF-1.7",new String(input.readAllBytes(),StandardCharsets.UTF_8));}});mock.verify();}
 @Test void blocksPathTraversal(){assertThrows(DomainException.class,()->new SupabaseResumeStorage(RestClient.create()).open("../private"));}
 @Test void uploadDoesNotReportSuccessWhenProviderFails(){var b=RestClient.builder();var mock=MockRestServiceServer.bindTo(b).build();mock.expect(requestTo("/bucket/resumes")).andRespond(withServerError());byte[] pdf="%PDF-1.7".getBytes();var adapter=new SupabaseResumeStorage(b.build());org.springframework.test.util.ReflectionTestUtils.setField(adapter,"reconciliationEnabled",true);assertThrows(DomainException.class,()->adapter.store(new ByteArrayInputStream(pdf),"a.pdf","application/pdf",pdf.length));mock.verify();}
}
