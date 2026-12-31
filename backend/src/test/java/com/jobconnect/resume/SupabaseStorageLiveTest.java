package com.jobconnect.resume;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.http.*;
import org.springframework.web.client.RestClient;
import org.springframework.test.util.ReflectionTestUtils;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;

/** Explicit opt-in. Exercises only one temporary Storage object; never connects to the business database. */
@EnabledIfEnvironmentVariable(named="JOBCONNECT_STORAGE_LIVE_TEST",matches="true")
class SupabaseStorageLiveTest {
 @Test void privateBucketUploadDownloadDeleteRoundTrip() throws Exception {
  Properties env=new Properties();try(var reader=Files.newBufferedReader(Path.of(".env"),StandardCharsets.UTF_8)){env.load(reader);}
  String url=env.getProperty("SUPABASE_URL","").trim().replaceAll("/+$","");
  String credential=env.getProperty("SUPABASE_SERVICE_ROLE_KEY","").trim();
  assertTrue(url.startsWith("https://")&&!credential.isBlank(),"Storage settings are missing");
  AtomicReference<String> attemptedKey=new AtomicReference<>();
  var factory=new org.springframework.http.client.JdkClientHttpRequestFactory(java.net.http.HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(10)).build());
  factory.setReadTimeout(java.time.Duration.ofSeconds(30));
  String storageBase=SupabaseResumeStorage.apiBaseUrl(url);
  RestClient client=RestClient.builder().baseUrl(storageBase).requestFactory(factory).defaultHeader("apikey",credential).defaultHeader("Authorization","Bearer "+credential)
   .requestInterceptor((request,body,execution)->{String path=request.getURI().getPath();if(request.getMethod()==HttpMethod.POST&&path.startsWith("/storage/v1/object/resumes/jobconnect/"))attemptedKey.set(path.substring("/storage/v1/object/resumes/".length()));return execution.execute(request,body);}).build();
  var storage=new SupabaseResumeStorage(client);ReflectionTestUtils.setField(storage,"reconciliationEnabled",true);
  String phase="private bucket check";boolean removed=false;
  try {
   storage.requireAvailable();
   byte[] pdf=pdf();phase="upload";
   var object=storage.store(new ByteArrayInputStream(pdf),"jobconnect-storage-test-"+UUID.randomUUID()+".pdf","application/pdf",pdf.length);
   assertEquals(attemptedKey.get(),object.storageKey());
   phase="download";try(var stream=storage.open(object.storageKey())){assertArrayEquals(pdf,stream.readAllBytes(),"Downloaded test file must match the uploaded bytes");}
   phase="anonymous access check";
   int anonymous=RestClient.builder().requestFactory(factory).build().get().uri(storageBase+"/object/authenticated/resumes/"+object.storageKey()).exchange((request,response)->response.getStatusCode().value());
   assertTrue(anonymous==400||anonymous==401||anonymous==403||anonymous==404,"Anonymous download must be denied");
   phase="delete";storage.delete(object.storageKey());removed=true;
   phase="cleanup verification";assertAbsent(client,object.storageKey());
   System.out.println("STORAGE LIVE CHECK: private bucket, upload, byte-identical download, anonymous access denied, delete and cleanup verified.");
  }catch(Exception failure){throw new AssertionError("Storage live check failed during "+phase+"; remote response and credentials suppressed");}
  finally {
   String key=attemptedKey.get();
   if(key!=null&&!removed){boolean clean=false;for(int retry=0;retry<3&&!clean;retry++){try{storage.delete(key);assertAbsent(client,key);clean=true;}catch(Exception ignored){}}if(!clean)throw new AssertionError("Temporary Storage object cleanup could not be verified; rerun cleanup before continuing");}
  }
 }
 private static void assertAbsent(RestClient client,String key){
  JsonNode list=client.post().uri("/object/list/resumes").contentType(MediaType.APPLICATION_JSON).body(Map.of("prefix","jobconnect/","search",key.substring("jobconnect/".length()),"limit",100,"offset",0)).retrieve().body(JsonNode.class);
  assertNotNull(list);assertTrue(list.isArray());for(var object:list)assertNotEquals(key,"jobconnect/"+object.path("name").asText(),"Temporary object must be absent after cleanup");
 }
 private static byte[] pdf() throws IOException {
  var out=new ByteArrayOutputStream();out.write("%PDF-1.4\n".getBytes(StandardCharsets.US_ASCII));
  String stream="BT /F1 12 Tf 40 100 Td (JobConnect temporary storage verification) Tj ET\n";
  String[] objects={"<< /Type /Catalog /Pages 2 0 R >>","<< /Type /Pages /Kids [3 0 R] /Count 1 >>","<< /Type /Page /Parent 2 0 R /MediaBox [0 0 400 200] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>","<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>","<< /Length "+stream.length()+" >>\nstream\n"+stream+"endstream"};
  int[] offsets=new int[objects.length];for(int i=0;i<objects.length;i++){offsets[i]=out.size();out.write(((i+1)+" 0 obj\n"+objects[i]+"\nendobj\n").getBytes(StandardCharsets.US_ASCII));}
  int xref=out.size();out.write(("xref\n0 6\n0000000000 65535 f \n").getBytes(StandardCharsets.US_ASCII));for(int offset:offsets)out.write(String.format(Locale.ROOT,"%010d 00000 n \n",offset).getBytes(StandardCharsets.US_ASCII));out.write(("trailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n"+xref+"\n%%EOF\n").getBytes(StandardCharsets.US_ASCII));return out.toByteArray();
 }
}
