package com.jobconnect.resume;

import com.fasterxml.jackson.databind.JsonNode;
import com.jobconnect.common.service.DomainException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import java.io.*;
import java.time.Duration;
import java.net.http.HttpClient;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import java.util.*;

@Component
@ConditionalOnProperty(name="jobconnect.storage.enabled",havingValue="true")
public class SupabaseResumeStorage implements ResumeStorage {
    static final int MAX_BYTES=10*1024*1024;
    private final RestClient client;
    @Value("${jobconnect.storage.reconcile-enabled:false}") private boolean reconciliationEnabled;
    @Override public void requireWritable(){if(!reconciliationEnabled)throw new DomainException(503,"Enable resume reconciliation before accepting storage writes");requireAvailable();}
    SupabaseResumeStorage(RestClient client) { this.client=client; }
    @org.springframework.beans.factory.annotation.Autowired
    public SupabaseResumeStorage(@Value("${jobconnect.storage.url}") String url,@Value("${jobconnect.storage.key}") String key) {
        if(!url.startsWith("https://")||key.isBlank())throw new IllegalStateException("Supabase Storage URL and backend credential must be configured");
        var factory=new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());factory.setReadTimeout(Duration.ofSeconds(30));
        client=RestClient.builder().baseUrl(apiBaseUrl(url)).requestFactory(factory).defaultHeader("apikey",key).defaultHeader("Authorization","Bearer "+key).build();
    }
    static String apiBaseUrl(String url){
        java.net.URI uri=java.net.URI.create(url.trim());
        if(!"https".equals(uri.getScheme())||uri.getHost()==null||uri.getUserInfo()!=null||uri.getQuery()!=null||uri.getFragment()!=null)throw new IllegalArgumentException("Invalid Supabase project URL");
        return uri.resolve("/storage/v1").toString();
    }
    public void requireAvailable(){try{JsonNode bucket=client.get().uri("/bucket/resumes").retrieve().body(JsonNode.class);if(bucket==null||!bucket.has("public")||bucket.get("public").asBoolean())throw new IllegalStateException();}catch(Exception e){throw unavailable();}}
    @Override public StoredObject store(InputStream input,String filename,String type,long size){
        if(size<1||size>MAX_BYTES)throw new DomainException(400,"CV must be between 1 byte and 10 MB");
        try {
            byte[] bytes=input.readNBytes(MAX_BYTES+1);validate(bytes,filename,type,size);requireWritable();
            String key="jobconnect/"+UUID.randomUUID();
            client.post().uri("/object/resumes/"+key).contentType(MediaType.parseMediaType(type)).header("x-upsert","false").body(bytes).retrieve().toBodilessEntity();
            return new StoredObject(key,bytes.length);
        }catch(DomainException e){throw e;}catch(Exception e){throw unavailable();}
    }
    static void validate(byte[] b,String filename,String type,long size){
        String name=filename==null?"":filename.toLowerCase(Locale.ROOT);
        boolean pdf=name.endsWith(".pdf")&&"application/pdf".equals(type)&&b.length>=5&&new String(b,0,5,java.nio.charset.StandardCharsets.US_ASCII).equals("%PDF-");
        boolean doc=name.endsWith(".doc")&&"application/msword".equals(type)&&b.length>=8&&Arrays.equals(Arrays.copyOf(b,8),new byte[]{(byte)0xd0,(byte)0xcf,0x11,(byte)0xe0,(byte)0xa1,(byte)0xb1,0x1a,(byte)0xe1});
        boolean docx=false;
        if(name.endsWith(".docx")&&"application/vnd.openxmlformats-officedocument.wordprocessingml.document".equals(type)) {
            try(var zip=new java.util.zip.ZipInputStream(new ByteArrayInputStream(b))){boolean types=false,document=false;long total=0;int entries=0;java.util.zip.ZipEntry entry;byte[] buffer=new byte[8192];while((entry=zip.getNextEntry())!=null){if(++entries>2000)throw new IOException();types|=entry.getName().equals("[Content_Types].xml");document|=entry.getName().equals("word/document.xml");int n;while((n=zip.read(buffer))!=-1){total+=n;if(total>50L*1024*1024)throw new IOException();}}docx=types&&document;}catch(IOException e){docx=false;}
        }
        if(size!=b.length||b.length>MAX_BYTES||!(pdf||doc||docx))throw new DomainException(400,"Invalid CV: PDF, DOC or DOCX required (maximum 10 MB)");
    }
    @Override public InputStream open(String key){checkKey(key);requireAvailable();try{byte[] body=client.get().uri("/object/authenticated/resumes/"+key).retrieve().body(byte[].class);if(body==null)throw unavailable();return new ByteArrayInputStream(body);}catch(Exception e){throw unavailable();}}
    @Override public void delete(String key){checkKey(key);requireAvailable();try{client.method(org.springframework.http.HttpMethod.DELETE).uri("/object/resumes").contentType(MediaType.APPLICATION_JSON).body(Map.of("prefixes",List.of(key))).retrieve().toBodilessEntity();}catch(Exception e){throw unavailable();}}
    JsonNode list(int offset){requireAvailable();try{return client.post().uri("/object/list/resumes").contentType(MediaType.APPLICATION_JSON).body(Map.of("prefix","jobconnect/","limit",100,"offset",offset,"sortBy",Map.of("column","name","order","asc"))).retrieve().body(JsonNode.class);}catch(Exception e){throw unavailable();}}
    private void checkKey(String key){if(key==null||!key.matches("jobconnect/[a-f0-9-]{36}"))throw new DomainException(400,"Unsupported storage key");}
    private DomainException unavailable(){return new DomainException(503,"Private resume storage unavailable; check backend configuration");}
}
