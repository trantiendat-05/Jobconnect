package com.jobconnect.system;

import com.jobconnect.JobConnectApplication;
import com.jobconnect.resume.*;
import com.jobconnect.user.*;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.io.*;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Real PostgreSQL and HTTP/browser workflow; Supabase business database is never selected. */
@EnabledIfEnvironmentVariable(named="JOBCONNECT_SYSTEM_TEST",matches="true")
class LocalSystemTest {
 @Test void isolatedPostgresAndBrowserWorkflows() throws Exception {
  try(var pg=EmbeddedPostgres.start()){
   String jdbc;try(var c=pg.getPostgresDatabase().getConnection()){jdbc=c.getMetaData().getURL();}
   assertTrue(jdbc.matches("jdbc:postgresql://(localhost|127\\.0\\.0\\.1):[0-9]+/postgres.*"),"System test must use its own loopback PostgreSQL");
   byte[] random=new byte[48];new java.security.SecureRandom().nextBytes(random);
   try(var ctx=(ServletWebServerApplicationContext)new SpringApplicationBuilder(JobConnectApplication.class,StorageTracker.class).run(
    "--server.port=0","--FRONTEND_URL=http://127.0.0.1:5174","--spring.datasource.url="+jdbc,"--spring.datasource.username=postgres","--spring.datasource.password=postgres",
    "--spring.flyway.enabled=false","--spring.jpa.hibernate.ddl-auto=create-drop","--spring.devtools.restart.enabled=false",
    "--jobconnect.jwt.secret-base64="+Base64.getEncoder().encodeToString(random),"--jobconnect.storage.enabled=true","--jobconnect.storage.reconcile-enabled=true",
    "--jobconnect.storage.reconcile-delay-ms=86400000","--logging.level.org.hibernate.orm.connections.pooling=OFF")){
    try{
     var sql=ctx.getBean(JdbcTemplate.class);for(int i=1;i<=3;i++){String role=List.of("CANDIDATE","EMPLOYER","ADMIN").get(i-1);sql.update("insert into roles(id,code,name,created_at) values (?,?,?,?)",(short)i,role,role,java.sql.Timestamp.from(Instant.now()));}
     sql.execute("create unique index uk_test_default_resume on resumes(candidate_id) where is_default = true");
     var admin=new User();admin.setEmail("admin@jobconnect.test");admin.setPasswordHash(ctx.getBean(PasswordEncoder.class).encode("Local-test-password-17"));admin.setRole(ctx.getBean(RoleRepository.class).findById((short)3).orElseThrow());admin.setCreatedAt(Instant.now());admin.setUpdatedAt(Instant.now());ctx.getBean(UserRepository.class).saveAndFlush(admin);
     var command=new ProcessBuilder("node","e2e/system.mjs").directory(Path.of("../frontend").toFile()).redirectErrorStream(true).redirectOutput(Path.of("target/system-browser.log").toFile());command.environment().put("JOBCONNECT_E2E_API","http://127.0.0.1:"+ctx.getWebServer().getPort());var process=command.start();boolean finished=process.waitFor(8,java.util.concurrent.TimeUnit.MINUTES);if(!finished)process.destroyForcibly();assertTrue(finished,"Browser workflow timed out");assertEquals(0,process.exitValue(),"Browser/API workflow failed; see target/system-browser.log");
    }finally{ctx.getBean(TrackedStorage.class).cleanup();}
   }
  }
 }
 @TestConfiguration(proxyBeanMethods=false) static class StorageTracker {
  @Bean @Primary TrackedStorage trackedStorage(SupabaseResumeStorage delegate){return new TrackedStorage(delegate);}
 }
 static class TrackedStorage implements ResumeStorage {
  private final SupabaseResumeStorage delegate;private final Set<String> keys=new HashSet<>();
  TrackedStorage(SupabaseResumeStorage d){delegate=d;}
  public void requireAvailable(){delegate.requireAvailable();}public void requireWritable(){delegate.requireWritable();}
  public StoredObject store(InputStream in,String filename,String type,long size){var object=delegate.store(in,filename,type,size);keys.add(object.storageKey());return object;}
  public InputStream open(String key){return delegate.open(key);}public void delete(String key){delegate.delete(key);keys.remove(key);}
  void cleanup(){for(String key:new HashSet<>(keys)){boolean done=false;for(int attempt=0;attempt<3&&!done;attempt++){try{delegate.delete(key);keys.remove(key);done=true;}catch(RuntimeException ignored){}}assertTrue(done,"Isolated test storage cleanup failed");}}
 }
}
