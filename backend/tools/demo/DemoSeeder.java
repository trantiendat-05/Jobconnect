import com.fasterxml.jackson.databind.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.*;
import java.time.*;
import java.util.*;

/** Manual insert-only tool. No Spring runner, migrations, schema changes, UPDATE or DELETE statements. */
public final class DemoSeeder {
    static final ObjectMapper JSON=new ObjectMapper().findAndRegisterModules();
    static final Path CACHE=Path.of(".demo-seed");
    static final String[] ORDER={"categories","skills","users","employer_profiles","candidate_profiles","companies","jobs","job_skills","candidate_skills","resumes","applications","saved_jobs","notifications"};
    static final Map<String,List<String>> IDENTITIES=Map.of("users",List.of("email","role_id"),"candidate_profiles",List.of("user_id"),"employer_profiles",List.of("user_id"),"companies",List.of("owner_id"),"jobs",List.of("company_id","created_by"),"resumes",List.of("candidate_id","storage_key"),"applications",List.of("candidate_id","job_id","resume_id"),"saved_jobs",List.of("candidate_id","job_id"),"notifications",List.of("user_id"));
    final Properties settings=new Properties();
    final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
    final DemoData data=new DemoData();
    final Map<String,Long> before=new LinkedHashMap<>(),inserted=new LinkedHashMap<>(),present=new LinkedHashMap<>();
    String storageBase;String phase="configuration";
    DemoSeeder() throws Exception {try(var reader=Files.newBufferedReader(Path.of(".env"),StandardCharsets.UTF_8)){settings.load(reader);}for(String key:List.of("SUPABASE_DB_URL","SUPABASE_DB_USERNAME","SUPABASE_DB_PASSWORD","SUPABASE_URL","SUPABASE_SERVICE_ROLE_KEY")){String external=System.getenv(key);if(external!=null&&!external.isBlank())settings.setProperty(key,external);if(settings.getProperty(key,"").isBlank())throw new SeedFailure("Missing backend setting: "+key);}URI uri=URI.create(settings.getProperty("SUPABASE_URL").trim());if(!"https".equals(uri.getScheme())||uri.getHost()==null||uri.getUserInfo()!=null)throw new SeedFailure("Invalid HTTPS Supabase project URL");storageBase=uri.resolve("/storage/v1").toString();}
    Connection connection() throws Exception {Properties p=new Properties();p.setProperty("user",settings.getProperty("SUPABASE_DB_USERNAME"));p.setProperty("password",settings.getProperty("SUPABASE_DB_PASSWORD"));p.setProperty("connectTimeout","15");p.setProperty("socketTimeout","90");return DriverManager.getConnection(settings.getProperty("SUPABASE_DB_URL"),p);}
    public static void main(String[] args){try{if(args.length!=1||!Set.of("--plan","--apply","--verify").contains(args[0]))throw new SeedFailure("Explicit --plan, --apply or --verify is required");new DemoSeeder().run(args[0]);}catch(Exception e){String message=e instanceof SeedFailure?e.getMessage():"Operation failed ("+e.getClass().getSimpleName()+"); transaction was not intentionally overwritten. Inspect configuration and rerun the manual tool.";System.err.println("DEMO SEED FAILED: "+message);System.exit(1);}}
    void run(String mode) throws Exception {
        phase="preflight";try(Connection c=connection()){
            c.setAutoCommit(false);
            if(!mode.equals("--apply"))c.setReadOnly(true);
            if(mode.equals("--apply"))try(var lock=c.prepareStatement("select pg_advisory_xact_lock(?)")){lock.setLong(1,742091502001L);lock.execute();}
            try(var s=c.createStatement();var r=s.executeQuery("select id,code from roles order by id")){Map<Short,String> roles=new HashMap<>();while(r.next())roles.put(r.getShort(1),r.getString(2));if(!"CANDIDATE".equals(roles.get((short)1))||!"EMPLOYER".equals(roles.get((short)2))||!"ADMIN".equals(roles.get((short)3)))throw new SeedFailure("Role IDs/codes do not match the agreed seed; nothing changed");}
            for(String table:ORDER)before.put(table,count(c,table,null));
            reuseCatalog(c,"categories");reuseCatalog(c,"skills");
            for(String table:ORDER)preflight(c,table);
            checkBucket();
            System.out.println("Preflight passed: schema roles, reserved identities, catalog references and private resumes bucket.");
            if(mode.equals("--plan")){System.out.println("Planned demo records (existing records will be preserved):");for(String table:ORDER)System.out.println(table+"="+data.tables.get(table).size());c.rollback();return;}
            if(mode.equals("--apply")){
                preparePdfs();
                var encoder=new BCryptPasswordEncoder();for(var row:data.tables.get("users"))row.put("password_hash",encoder.encode(DemoData.PASSWORD));
                for(var row:data.tables.get("resumes"))prepareObject(c,row);
                phase="database inserts";
                for(String table:ORDER){int added=insert(c,table);inserted.put(table,(long)added);}
                verify(c,true);
                c.commit();
                System.out.println("Database transaction committed. Insert-only seed complete.");
            }else{verify(c,true);c.rollback();System.out.println("Read-only verification complete.");}
        }
        try(Connection c=connection()){c.setReadOnly(true);verify(c,true);Map<String,Object> report=new LinkedHashMap<>();report.put("mode",mode);report.put("verifiedAt",Instant.now().toString());report.put("beforeTotals",before);report.put("insertedThisRun",inserted);report.put("demoCounts",present);Map<String,Long> totals=new LinkedHashMap<>();for(String table:ORDER)totals.put(table,count(c,table,null));report.put("databaseTotals",totals);report.put("demoUserRoles",distribution(c,"users","role_id"));report.put("bcryptAccountCount",bcryptCount(c));report.put("jobStatuses",distribution(c,"jobs","status"));report.put("applicationStatuses",distribution(c,"applications","status"));Files.createDirectories(CACHE);JSON.writerWithDefaultPrettyPrinter().writeValue(CACHE.resolve("report.json").toFile(),report);System.out.println(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(report));}
    }
    void reuseCatalog(Connection c,String table) throws Exception {
        Map<UUID,UUID> replacement=new HashMap<>();
        for(var row:data.tables.get(table))try(var s=c.prepareStatement("select id,is_active from "+table+" where lower(name)=lower(?)")){s.setString(1,(String)row.get("name"));try(var r=s.executeQuery()){if(r.next()){UUID actual=r.getObject(1,UUID.class);if(!r.getBoolean(2))throw new SeedFailure("An inactive catalog name conflicts with the demo; no existing item will be changed");if(r.next())throw new SeedFailure("Ambiguous case-insensitive catalog names");UUID planned=(UUID)row.get("id");replacement.put(planned,actual);row.put("id",actual);}}}
        for(var rows:data.tables.values())for(var row:rows)for(String field:table.equals("categories")?List.of("category_id"):List.of("skill_id")){Object old=row.get(field);if(old instanceof UUID uuid&&replacement.containsKey(uuid))row.put(field,replacement.get(uuid));}
    }
    void preflight(Connection c,String table) throws Exception {
        if(table.equals("job_skills")||table.equals("candidate_skills"))return;
        Map<UUID,LinkedHashMap<String,Object>> expected=new HashMap<>();for(var row:data.tables.get(table))expected.put((UUID)row.get("id"),row);
        try(var s=c.prepareStatement("select * from "+table+" where id=any(?)")){s.setArray(1,c.createArrayOf("uuid",expected.keySet().toArray()));try(var r=s.executeQuery()){while(r.next()){var row=expected.get(r.getObject("id",UUID.class));for(String field:IDENTITIES.getOrDefault(table,table.equals("categories")||table.equals("skills")?List.of("name"):List.of()))if(!Objects.equals(String.valueOf(r.getObject(field)),String.valueOf(row.get(field))))throw new SeedFailure("Reserved identity conflict in "+table+"; existing row preserved");}}}
        if(table.equals("users")){Map<String,UUID> emails=new HashMap<>();for(var row:data.tables.get(table))emails.put((String)row.get("email"),(UUID)row.get("id"));try(var s=c.prepareStatement("select id,email from users where lower(email)=any(?)")){s.setArray(1,c.createArrayOf("text",emails.keySet().toArray()));try(var r=s.executeQuery()){while(r.next())if(!r.getObject(1,UUID.class).equals(emails.get(r.getString(2).toLowerCase(Locale.ROOT))))throw new SeedFailure("Demo email already belongs to another ID; account preserved");}}}
    }
    void preparePdfs() throws Exception {
        phase="PDF preparation";Files.createDirectories(CACHE);List<Map<String,Object>> cvs=new ArrayList<>();for(int i=1;i<=10;i++){int category=(i-1)%12;var skills=Arrays.stream(DemoData.DOMAIN_SKILLS[category]).limit(4).mapToObj(index->DemoData.SKILLS[index-1]).toList();cvs.add(DemoData.row("file",String.format(Locale.ROOT,"cv-demo-%02d.pdf",i),"name",DemoData.NAMES[i-1],"email",DemoData.email("candidate",i),"headline",DemoData.POSITIONS[category][0],"category",DemoData.CATEGORIES[category],"location",DemoData.CITIES[(i-1)%10],"skills",skills,"task",DemoData.TASKS[category],"marker",DemoData.id("resume",i).toString()));}
        JSON.writerWithDefaultPrettyPrinter().writeValue(CACHE.resolve("cv-input.json").toFile(),cvs);
        Process p=new ProcessBuilder("node","tools/demo/generate-cvs.mjs",CACHE.toAbsolutePath().toString()).inheritIO().start();if(!p.waitFor(120,java.util.concurrent.TimeUnit.SECONDS)){p.destroyForcibly();throw new SeedFailure("PDF generator timed out");}if(p.exitValue()!=0)throw new SeedFailure("PDF generation failed");
    }
    void prepareObject(Connection c,LinkedHashMap<String,Object> row) throws Exception {
        phase="private PDF upload";String key=(String)row.get("storage_key");byte[] local=Files.readAllBytes(CACHE.resolve((String)row.get("original_filename")));if(!isPdf(local))throw new SeedFailure("Invalid generated PDF");
        Long existingSize=null;try(var s=c.prepareStatement("select file_size_bytes from resumes where id=?")){s.setObject(1,row.get("id"));try(var r=s.executeQuery()){if(r.next())existingSize=r.getLong(1);}}
        var remote=request("GET","/object/authenticated/resumes/"+key,null,null);
        if(remote.statusCode()==200){
            if(existingSize!=null){if(!isPdf(remote.body())||remote.body().length!=existingSize)throw new SeedFailure("An existing demo CV no longer matches its metadata; preserved without overwrite");row.put("file_size_bytes",existingSize);return;}
            String fingerprint=hash(remote.body());Path proof=CACHE.resolve(row.get("id")+".sha256");if(!Files.exists(proof)||!Files.readString(proof).trim().equals(fingerprint))throw new SeedFailure("Unowned storage key collision; remote object preserved");row.put("file_size_bytes",(long)remote.body().length);return;
        }
        requireMissing(remote);
        if(existingSize!=null&&existingSize!=local.length)throw new SeedFailure("Cannot safely restore a missing PDF with different cached bytes");
        Path proof=CACHE.resolve(row.get("id")+".sha256");Files.writeString(proof,hash(local),StandardCharsets.US_ASCII);
        var upload=request("POST","/object/resumes/"+key,local,"application/pdf");if(upload.statusCode()!=200&&upload.statusCode()!=201)throw new SeedFailure("Private PDF upload rejected (HTTP "+upload.statusCode()+"); no remote file was overwritten");
        var downloaded=request("GET","/object/authenticated/resumes/"+key,null,null);if(downloaded.statusCode()!=200||!Arrays.equals(local,downloaded.body()))throw new SeedFailure("Uploaded PDF verification failed; rerun will reconcile the deterministic key");row.put("file_size_bytes",(long)local.length);
    }
    int insert(Connection c,String table) throws Exception {
        var rows=data.tables.get(table);var columns=new ArrayList<>(rows.get(0).keySet());String keys=table.equals("job_skills")?"job_id,skill_id":table.equals("candidate_skills")?"candidate_id,skill_id":"id";
        String sql="insert into "+table+" ("+String.join(",",columns)+") values ("+String.join(",",Collections.nCopies(columns.size(),"?"))+") on conflict ("+keys+") do nothing";
        int total=0;try(var s=c.prepareStatement(sql)){for(var row:rows){for(int i=0;i<columns.size();i++){Object value=row.get(columns.get(i));s.setObject(i+1,value instanceof Instant instant?OffsetDateTime.ofInstant(instant,ZoneOffset.UTC):value);}s.addBatch();}for(int result:s.executeBatch())if(result>0)total+=result;else if(result==Statement.SUCCESS_NO_INFO)throw new SeedFailure("Cannot determine inserted row count safely");}return total;
    }
    long count(Connection c,String table,List<UUID> ids) throws Exception {String where=ids==null?"":" where id=any(?)";try(var s=c.prepareStatement("select count(*) from "+table+where)){if(ids!=null)s.setArray(1,c.createArrayOf("uuid",ids.toArray()));try(var r=s.executeQuery()){r.next();return r.getLong(1);}}}
    void verify(Connection c,boolean files) throws Exception {
        phase="data verification";for(String table:ORDER){if(table.endsWith("_skills")){String parent=table.equals("job_skills")?"job_id":"candidate_id";var rows=data.tables.get(table);String tuples=String.join(",",Collections.nCopies(rows.size(),"(?,?)"));try(var s=c.prepareStatement("select count(*) from "+table+" where ("+parent+",skill_id) in ("+tuples+")")){int n=1;for(var row:rows){s.setObject(n++,row.get(parent));s.setObject(n++,row.get("skill_id"));}try(var r=s.executeQuery()){r.next();present.put(table,r.getLong(1));}}}else present.put(table,count(c,table,data.tables.get(table).stream().map(r->(UUID)r.get("id")).toList()));if(present.get(table)!=data.tables.get(table).size())throw new SeedFailure("Unexpected demo record count in "+table);}
        for(String sql:List.of("select count(*) from applications a join resumes r on r.id=a.resume_id where a.id=any(?) and a.candidate_id<>r.candidate_id","select count(*) from jobs j join companies c on c.id=j.company_id where j.id=any(?) and j.created_by<>c.owner_id","select count(*) from applications a join jobs j on j.id=a.job_id where a.id=any(?) and (a.applied_at<j.published_at or a.applied_at>=j.expires_at)")){String table=sql.contains("from jobs j")?"jobs":"applications";try(var s=c.prepareStatement(sql)){s.setArray(1,c.createArrayOf("uuid",data.tables.get(table).stream().map(r->r.get("id")).toArray()));try(var r=s.executeQuery()){r.next();if(r.getLong(1)!=0)throw new SeedFailure("Cross-table business rule verification failed");}}}
        if(files)for(var row:data.tables.get("resumes")){var remote=request("GET","/object/authenticated/resumes/"+row.get("storage_key"),null,null);if(remote.statusCode()!=200||!isPdf(remote.body()))throw new SeedFailure("A demo PDF is unavailable");try(var s=c.prepareStatement("select file_size_bytes from resumes where id=?")){s.setObject(1,row.get("id"));try(var r=s.executeQuery()){r.next();if(r.getLong(1)!=remote.body().length)throw new SeedFailure("PDF size does not match database metadata");}}}
    }
    long bcryptCount(Connection c) throws Exception {long count=0;try(var s=c.prepareStatement("select password_hash from users where id=any(?)")){s.setArray(1,c.createArrayOf("uuid",data.tables.get("users").stream().map(r->r.get("id")).toArray()));try(var r=s.executeQuery()){while(r.next())if(r.getString(1).matches("\\$2[aby]\\$[0-9]{2}\\$[./A-Za-z0-9]{53}"))count++;}}if(count!=46)throw new SeedFailure("Some demo accounts do not have BCrypt hashes");return count;}
    Map<String,Long> distribution(Connection c,String table,String field) throws Exception {Map<String,Long> result=new LinkedHashMap<>();try(var s=c.prepareStatement("select "+field+",count(*) from "+table+" where id=any(?) group by "+field+" order by "+field)){s.setArray(1,c.createArrayOf("uuid",data.tables.get(table).stream().map(r->r.get("id")).toArray()));try(var r=s.executeQuery()){while(r.next())result.put(r.getString(1),r.getLong(2));}}return result;}
    void checkBucket() throws Exception {var response=request("GET","/bucket/resumes",null,null);if(response.statusCode()!=200)throw new SeedFailure("Cannot access resumes bucket (HTTP "+response.statusCode()+")");JsonNode bucket=JSON.readTree(response.body());if(!bucket.has("public")||bucket.get("public").asBoolean())throw new SeedFailure("resumes must be a private bucket; bucket configuration was not changed");}
    HttpResponse<byte[]> request(String method,String path,byte[] body,String type) throws Exception {var builder=HttpRequest.newBuilder(URI.create(storageBase+path)).timeout(Duration.ofSeconds(45)).header("apikey",settings.getProperty("SUPABASE_SERVICE_ROLE_KEY")).header("Authorization","Bearer "+settings.getProperty("SUPABASE_SERVICE_ROLE_KEY"));if(type!=null)builder.header("Content-Type",type).header("x-upsert","false");return http.send(builder.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofByteArray(body)).build(),HttpResponse.BodyHandlers.ofByteArray());}
    void requireMissing(HttpResponse<byte[]> response) throws Exception {if(response.statusCode()==404)return;if(response.statusCode()==400){var error=JSON.readTree(response.body());if(error.path("statusCode").asText().equals("404")||error.path("error").asText().equalsIgnoreCase("not_found")||error.path("message").asText().equalsIgnoreCase("Object not found"))return;}throw new SeedFailure("Storage object check failed (HTTP "+response.statusCode()+"); upload stopped");}
    static boolean isPdf(byte[] bytes){return bytes.length>5&&new String(bytes,0,5,StandardCharsets.US_ASCII).equals("%PDF-");}
    static String hash(byte[] bytes) throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
    static final class SeedFailure extends RuntimeException {SeedFailure(String message){super(message);}}
}
