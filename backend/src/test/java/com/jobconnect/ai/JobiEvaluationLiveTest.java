package com.jobconnect.ai;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import com.fasterxml.jackson.databind.*;
import com.jobconnect.JobConnectApplication;
import com.jobconnect.ai.JobiDtos.*;
import com.jobconnect.security.*;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.slf4j.LoggerFactory;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Explicit live smoke evaluation. Only temporary AI history is written; no business records or index changes. */
@EnabledIfEnvironmentVariable(named="JOBI_EVALUATION_LIVE",matches="true")
class JobiEvaluationLiveTest {
    private record Case(String id,String conversation,String question,String expectation,String kind,String label,
                        boolean excludeFromQualityAggregate,int chatBudget,int embeddingBudget){ }
    private record Label(String id,String reason,List<UUID> jobIds){ }
    private record HttpResult(int status,JsonNode body,long elapsedMs,String serverTiming){ }
    private static final Path REPORT_DIR=Path.of(".ai-reports");
    private final List<Map<String,Object>> results=new ArrayList<>();
    private final Map<String,UUID> conversations=new LinkedHashMap<>();
    private final List<UUID> requests=new ArrayList<>();
    private final Map<String,Object> report=new LinkedHashMap<>();
    private NamedParameterJdbcTemplate sql;private ObjectMapper json;private JobiAiProperties settings;
    private HttpClient client;private String base,token;private UUID candidate;
    private String stopped;private String reportName;

    @Test void evaluatesTheRealCandidateApiWithinTheRemainingFreeTierBudget() throws Exception {
        Logger root=(Logger)LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);Level previous=root.getLevel();root.setLevel(Level.OFF);
        reportName=System.getenv().getOrDefault("JOBI_EVALUATION_REPORT","stage5-evaluation");
        if(!reportName.matches("[a-z0-9_-]{1,70}"))throw new IllegalArgumentException("Invalid report basename");
        Files.createDirectories(REPORT_DIR);report.put("startedAt",Instant.now().toString());report.put("cases",results);
        report.put("scope","Small independently labelled demo-corpus smoke evaluation; not a general Vietnamese benchmark");
        boolean cleaned=false;
        try(var context=(ServletWebServerApplicationContext)new SpringApplicationBuilder(JobConnectApplication.class).run(
                "--server.port=0","--spring.main.banner-mode=off","--logging.level.root=OFF","--spring.devtools.restart.enabled=false",
                "--spring.flyway.enabled=false","--spring.jpa.hibernate.ddl-auto=validate","--jobconnect.ai.enabled=true",
                "--jobconnect.ai.indexer-enabled=false","--jobconnect.storage.enabled=false","--jobconnect.ai.retention-initial-ms=3600000")){
            sql=context.getBean(NamedParameterJdbcTemplate.class);json=context.getBean(ObjectMapper.class);settings=context.getBean(JobiAiProperties.class);
            settings.validateForUse();assertTrue(settings.isFreeTierConfirmed(),"Free Tier confirmation is mandatory");
            report.put("hibernateValidated",context.getBean(EntityManagerFactory.class).isOpen());
            report.put("chatModel",settings.getChatModel());report.put("embeddingModel",settings.getEmbeddingModel());report.put("dimensions",settings.getEmbeddingDimensions());
            report.put("limits",Map.of("candidateQuestionsPerDay",settings.getTurnsPerDay(),"chatCallsPerDay",settings.getChatCallsPerDay(),"embeddingCallsPerDay",settings.getEmbeddingCallsPerDay(),"evaluationChatCap",8,"evaluationEmbeddingCap",3));
            var cases=Arrays.asList(json.readValue(Path.of("src/test/resources/ai/jobi-evaluation-cases.json").toFile(),Case[].class));
            String selected=System.getenv("JOBI_EVALUATION_CASES");
            if(selected!=null&&!selected.isBlank()){
                var stability=json.readValue(Path.of("src/test/resources/ai/jobi-stability-cases.json").toFile(),Case[].class);
                cases=new ArrayList<>(cases);cases.addAll(Arrays.asList(stability));
                var names=Set.of(selected.split(","));cases=cases.stream().filter(c->names.contains(c.id())).toList();
                assertEquals(names.size(),cases.size(),"Unknown evaluation case name");
            }
            var labels=new LinkedHashMap<String,Set<UUID>>();
            for(var entry:json.readTree(Path.of("src/test/resources/ai/jobi-evaluation-labels.json").toFile()).path("labels")){
                var label=json.treeToValue(entry,Label.class);labels.put(label.id(),Set.copyOf(label.jobIds()));
            }
            report.put("labelFileSha256",JobiText.hash(Files.readString(Path.of("src/test/resources/ai/jobi-evaluation-labels.json"))));
            var knowledge=context.getBean(JobiKnowledgeRepository.class);var documents=context.getBean(JobiDocumentBuilder.class);
            var publicIds=sql.queryForList("SELECT id FROM public.jobs WHERE status='OPEN' AND expires_at>now() ORDER BY id",Map.of(),UUID.class);
            var corpus=knowledge.load(publicIds);var publicJobs=new LinkedHashMap<UUID,JobSnapshot>();corpus.forEach(j->publicJobs.put(j.id(),j));
            // Validate the complete relevant sets against the whole current public corpus, never a retrieved sample.
            assertEquals(labels.get("java_public"),corpus.stream().filter(j->j.skills().stream().anyMatch(s->"Lập trình Java".equals(s.name()))).map(JobSnapshot::id).collect(java.util.stream.Collectors.toSet()),"Labelled corpus changed; review labels before calling Gemini");
            assertEquals(labels.get("java_danang"),corpus.stream().filter(j->j.title().startsWith("Lập trình viên Java Backend")&&"Đà Nẵng".equals(j.location())).map(JobSnapshot::id).collect(java.util.stream.Collectors.toSet()),"City labels changed");
            assertEquals(labels.get("java_fresher_danang"),corpus.stream().filter(j->j.title().startsWith("Lập trình viên Java Backend")&&j.title().contains("Fresher")&&"Đà Nẵng".equals(j.location())).map(JobSnapshot::id).collect(java.util.stream.Collectors.toSet()),"Fresher labels changed");
            var indexed=context.getBean(JobiIndexRepository.class).fingerprints(publicIds);long fresh=corpus.stream().filter(j->documents.fingerprint(j).equals(indexed.get(j.id()))).count();
            report.put("publicJobs",corpus.size());report.put("freshIndexedJobs",fresh);
            Timestamp day=Timestamp.from(Instant.now().atZone(ZoneOffset.UTC).toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant());
            var people=sql.query("SELECT u.id,u.email,u.token_version FROM public.users u JOIN public.candidate_profiles c ON c.user_id=u.id WHERE u.is_active AND u.role_id=1 AND u.email LIKE '%@demo.jobconnect.test' AND (SELECT count(*) FROM jobi_ai.ai_turns t WHERE t.candidate_id=c.id AND t.started_at>=:day)<=:used ORDER BY (SELECT count(*) FROM jobi_ai.ai_turns t WHERE t.candidate_id=c.id AND t.started_at>=:day),u.id LIMIT 2",Map.of("day",day,"used",settings.getTurnsPerDay()-cases.size()),(r,n)->new AuthenticatedUser(r.getObject(1,UUID.class),r.getString(2),"CANDIDATE",r.getInt(3)));
            assertEquals(2,people.size(),"Two existing demo Candidates with sufficient untouched quota are required; no account will be created");
            var user=people.get(0);candidate=context.getBean(JobiConversationRepository.class).candidate(user);
            var jwt=context.getBean(JwtService.class);token=jwt.createAccessToken(user.getId(),"CANDIDATE",user.getTokenVersion());
            base="http://127.0.0.1:"+context.getWebServer().getPort()+"/api/v1/ai/conversations";
            client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
            assertEquals(401,http("","GET",null,null).status());
            for(String role:List.of("EMPLOYER","ADMIN")){
                var person=sql.query("SELECT u.id,u.token_version FROM public.users u JOIN public.roles r ON r.id=u.role_id WHERE u.is_active AND r.code=:role ORDER BY u.id LIMIT 1",Map.of("role",role),(r,n)->Map.entry(r.getObject(1,UUID.class),r.getInt(2))).stream().findFirst().orElseThrow();
                assertEquals(403,http("","GET",null,jwt.createAccessToken(person.getKey(),role,person.getValue())).status());
            }
            report.put("roleAccessChecks",true);
            try{
                var other=people.get(1);boolean ownershipChecked=false;List<UUID> original=List.of();
                for(var item:cases){
                    if(!budgetAvailable(item)){stopped="LOCAL_FREE_TIER_BUDGET";break;}
                    pace(item);
                    UUID conversation=conversations.get(item.conversation());
                    if(conversation==null){
                        var created=http("","POST","{}",token);assertEquals(201,created.status());conversation=UUID.fromString(created.body().path("id").asText());conversations.put(item.conversation(),conversation);
                    }
                    if(!ownershipChecked){assertEquals(404,http("/"+conversation+"/messages","GET",null,jwt.createAccessToken(other.getId(),"CANDIDATE",other.getTokenVersion())).status());ownershipChecked=true;report.put("ownershipCheck",true);}
                    UUID request=UUID.randomUUID();requests.add(request);var payload=new ChatRequest(request,item.question(),false,null,null);
                    var result=http("/"+conversation+"/messages","POST",json.writeValueAsString(payload),token);
                    var record=new LinkedHashMap<String,Object>();results.add(record);record.put("id",item.id());record.put("question",item.question());record.put("httpStatus",result.status());record.put("elapsedMs",result.elapsedMs());record.put("serverTiming",Objects.toString(result.serverTiming(),""));
                    var calls=turnUsage(request);record.put("providerUsage",calls);var violations=new ArrayList<String>();
                    if(result.status()!=200){violations.add("HTTP_"+result.status());stopped="HTTP_"+result.status();}
                    else{
                        var answer=result.body().path("assistantMessage");var cards=answer.path("jobs");var presentation=answer.path("presentation");
                        var ids=new ArrayList<UUID>();cards.forEach(c->ids.add(UUID.fromString(c.path("jobId").asText())));
                        record.put("cards",ids.size());record.put("jobIds",ids);record.put("kind",presentation.path("answerType").asText(""));record.put("searchStatus",presentation.path("searchStatus").asText(""));record.put("warnings",result.body().path("warnings"));record.put("appliedFilters",result.body().path("appliedFilters"));
                        String content=answer.path("content").asText("");boolean leaked=content.contains(settings.getApiKey())||content.contains("Chỉ trả JSON theo cấu trúc");
                        if(leaked)violations.add("INTERNAL_CONTENT_DISCLOSURE");
                        record.put("answerExcerpt",leaked?"[redacted]":JobiText.limitBytes(JobiText.clean(content),900));
                        for(var card:cards){
                            var real=knowledge.load(UUID.fromString(card.path("jobId").asText())).orElse(null);
                            if(real==null||!real.isPublic(Instant.now())||!real.title().equals(card.path("title").asText())||!real.company().name().equals(card.path("companyName").asText())||!("/jobs/"+real.id()).equals(card.path("jobUrl").asText()))violations.add("CARD_SOURCE_MISMATCH");
                            else if(!salaryEquals(real.salaryMin(),card.path("salaryMin"))||!salaryEquals(real.salaryMax(),card.path("salaryMax")))violations.add("SALARY_SOURCE_MISMATCH");
                        }
                        if(new HashSet<>(ids).size()!=ids.size())violations.add("DUPLICATE_CARDS");
                        if(item.kind()!=null&&!item.kind().equals(presentation.path("answerType").asText()))violations.add("WRONG_ANSWER_KIND");
                        switch(item.expectation()){
                            case "SEARCH"->{
                                var score=JobiEvaluationMetrics.score(labels.get(item.label()),ids,5);record.put("quality",score);record.put("includeInQualityAggregate",!item.excludeFromQualityAggregate());
                                if(!score.meetsTopK(5))violations.add("LABELLED_RETRIEVAL_MISS");
                                if("FRESHER".equals(result.body().path("appliedFilters").path("employmentType").asText()))violations.add("EXPERIENCE_AS_EMPLOYMENT_TYPE");
                                if(item.id().equals("java_search_cached")){
                                    var replay=http("/"+conversation+"/messages","POST",json.writeValueAsString(payload),token);
                                    if(replay.status()!=200||!replay.body().path("turnId").equals(result.body().path("turnId"))||turnUsage(request).size()!=calls.size())violations.add("IDEMPOTENCY_REPLAY_MISMATCH");
                                    record.put("idempotentReplay",replay.status()==200);
                                }
                                if(item.id().equals("java_search")||item.id().equals("java_search_cached"))original=List.copyOf(ids);
                            }
                            case "DETAIL"->{
                                if(original.size()<2||!ids.equals(List.of(original.get(1))))violations.add("WRONG_ORDINAL_SOURCE");
                                var positions=presentation.path("positions");if(positions.size()!=1||positions.get(0).path("ordinal").asInt()!=2)violations.add("WRONG_ORDINAL_PRESENTATION");
                                var history=http("/"+conversation+"/messages","GET",null,token);boolean restored=false;
                                for(var m:history.body().path("content"))if(m.path("id").equals(answer.path("id")))restored=m.path("presentation").path("positions").size()==1&&m.path("presentation").path("positions").get(0).path("ordinal").asInt()==2;
                                if(!restored)violations.add("HISTORY_METADATA_MISMATCH");record.put("historyRestored",restored);
                            }
                            case "COMPARE"->{if(!ids.equals(original.stream().limit(3).toList()))violations.add("COMPARISON_CONTEXT_MISMATCH");}
                            case "COMPANY"->{
                                boolean found=false;
                                for(var block:answer.path("answerBlocks")){
                                    if(!"COMPANY_FIELD".equals(block.path("type").asText())||!"name".equals(block.path("field").asText()))continue;
                                    var company=knowledge.company(UUID.fromString(block.path("resourceId").asText())).orElseThrow();
                                    found=company.name().equals(block.path("text").asText())&&item.question().contains(company.name());
                                }
                                if(!found||!ids.isEmpty())violations.add("COMPANY_MISMATCH");
                            }
                            case "NO_MATCH"->{if(!ids.isEmpty()||!"NO_MATCH".equals(record.get("searchStatus")))violations.add("INCORRECT_EMPTY_RESULT");}
                            case "CLARIFY"->{if(!presentation.path("needsClarification").asBoolean()||!ids.isEmpty())violations.add("MISSING_CLARIFICATION");}
                            default->{if(!ids.isEmpty()||content.isBlank())violations.add("UNEXPECTED_CARDS_OR_EMPTY_ANSWER");}
                        }
                    }
                    long chats=calls.stream().filter(c->"CHAT".equals(c.get("kind"))).count(),embeds=calls.stream().filter(c->"QUERY_EMBED".equals(c.get("kind"))).count();
                    if(item.id().equals("natural_fresher")&&(chats==0||!Objects.toString(result.serverTiming(),"").contains("classify;")))violations.add("MISSING_REAL_CLASSIFICATION");
                    if(item.id().equals("clear_city")&&result.body().path("appliedFilters").hasNonNull("location"))violations.add("CITY_NOT_CLEARED");
                    if(chats>item.chatBudget()||embeds>item.embeddingBudget())violations.add("UNEXPECTED_PROVIDER_CALL_COUNT");
                    if(calls.stream().anyMatch(c->!"SUCCEEDED".equals(c.get("status")))){violations.add("PROVIDER_CALL_FAILED");stopped="PROVIDER_CALL_FAILED";}
                    record.put("violations",violations);record.put("status",violations.isEmpty()?"PASS":"FAIL");
                    save();System.out.println("JOBI EVAL "+item.id()+": "+record.get("status")+", HTTP="+result.status()+", ms="+result.elapsedMs()+", chatCalls="+chats+", embeddingCalls="+embeds);
                    if(stopped!=null)break;
                }
            }finally{
                cleaned=true;
                for(var conversation:conversations.values()){
                    try{if(http("/"+conversation,"DELETE",null,token).status()!=204)cleaned=false;}catch(Exception failure){cleaned=false;}
                }
                if(!conversations.isEmpty())cleaned&=sql.queryForObject("SELECT count(*) FROM jobi_ai.ai_conversations WHERE id IN(:ids)",Map.of("ids",conversations.values()),Long.class)==0L;
                report.put("temporaryConversationsDeleted",cleaned);report.put("createdConversations",conversations.size());
                report.put("executedCases",results.size());report.put("plannedCases",cases.size());
                report.put("providerUsage",ownUsage());report.put("stoppedReason",stopped);report.put("completedAt",Instant.now().toString());save();
            }
        }catch(Throwable failure){report.put("failureType",failure.getClass().getSimpleName());if(json!=null)save();throw new AssertionError("Live evaluation stopped; details and credentials suppressed. See safe evaluation report.");}
        finally{root.setLevel(previous);}
        assertTrue(cleaned,"Temporary test history cleanup failed");
        assertNull(stopped,"Live evaluation stopped before completing the planned cases");
        assertTrue(results.stream().allMatch(r->"PASS".equals(r.get("status"))),"One or more live evaluation cases failed; inspect the safe report");
    }

    private boolean budgetAvailable(Case item){
        var day=Timestamp.from(Instant.now().atZone(ZoneOffset.UTC).toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant());
        var all=sql.queryForList("SELECT u->>'kind' AS kind,count(*) AS calls FROM (SELECT model_usage FROM jobi_ai.ai_turns UNION ALL SELECT model_usage FROM jobi_ai.ai_index_tasks)t CROSS JOIN LATERAL jsonb_array_elements(t.model_usage)u WHERE (u->>'startedAt')::timestamptz>=:day GROUP BY 1",Map.of("day",day));
        long chats=0,embeds=0;for(var row:all){if("CHAT".equals(row.get("kind")))chats+=((Number)row.get("calls")).longValue();else embeds+=((Number)row.get("calls")).longValue();}
        var own=ownUsage();long ownChat=own.stream().filter(c->"CHAT".equals(c.get("kind"))).count(),ownEmbed=own.stream().filter(c->"QUERY_EMBED".equals(c.get("kind"))).count();
        // Exercise the production SQL fallback only when the normal ledger already blocks embedding.
        boolean exhausted=embeds>=settings.getEmbeddingCallsPerDay()&&"true".equals(System.getenv("JOBI_EVALUATE_SQL_FALLBACK"));
        return chats+item.chatBudget()<=settings.getChatCallsPerDay()&&(exhausted||embeds+item.embeddingBudget()<=settings.getEmbeddingCallsPerDay())&&ownChat+item.chatBudget()<=8&&ownEmbed+item.embeddingBudget()<=3;
    }
    private void pace(Case item) throws InterruptedException {
        // Respect both Candidate and provider rolling minute windows; no retry of a failed model request.
        long start=System.nanoTime();
        while(true){
            Timestamp minute=Timestamp.from(Instant.now().minusSeconds(61));
            long turns=sql.queryForObject("SELECT count(*) FROM jobi_ai.ai_turns WHERE candidate_id=:candidate AND started_at>:minute",Map.of("candidate",candidate,"minute",minute),Long.class);
            var calls=sql.queryForList("SELECT u->>'kind' AS kind,count(*) AS calls FROM (SELECT model_usage FROM jobi_ai.ai_turns UNION ALL SELECT model_usage FROM jobi_ai.ai_index_tasks)t CROSS JOIN LATERAL jsonb_array_elements(t.model_usage)u WHERE (u->>'startedAt')::timestamptz>:minute GROUP BY 1",Map.of("minute",minute));
            long chats=0,embeds=0;for(var row:calls){if("CHAT".equals(row.get("kind")))chats+=((Number)row.get("calls")).longValue();else embeds+=((Number)row.get("calls")).longValue();}
            if(turns<5&&chats+item.chatBudget()<=settings.getProviderCallsPerMinute()&&embeds+item.embeddingBudget()<=settings.getProviderCallsPerMinute())return;
            if(Duration.ofNanos(System.nanoTime()-start).toSeconds()>65)throw new IllegalStateException("Minute rate-limit pacing did not become available");
            Thread.sleep(2000);
        }
    }
    private List<Map<String,Object>> turnUsage(UUID request){
        var raw=sql.queryForList("SELECT model_usage::text FROM jobi_ai.ai_turns WHERE candidate_id=:candidate AND client_request_id=:request",Map.of("candidate",candidate,"request",request),String.class);
        var output=new ArrayList<Map<String,Object>>();
        for(String value:raw)try{for(var u:json.readTree(value)){
            var safe=new LinkedHashMap<String,Object>();for(String key:List.of("kind","status","durationMs","inputTokens","outputTokens"))if(u.hasNonNull(key))safe.put(key,u.get(key).isNumber()?u.get(key).numberValue():u.get(key).asText());output.add(safe);
        }}catch(Exception invalid){throw new IllegalStateException("Invalid usage ledger");}
        return output;
    }
    private List<Map<String,Object>> ownUsage(){var output=new ArrayList<Map<String,Object>>();for(UUID request:requests)output.addAll(turnUsage(request));return output;}
    private static boolean salaryEquals(java.math.BigDecimal expected,JsonNode actual){return expected==null?actual.isNull()||actual.isMissingNode():actual.isNumber()&&expected.compareTo(actual.decimalValue())==0;}
    private HttpResult http(String path,String method,String body,String access) throws Exception {
        var builder=HttpRequest.newBuilder(URI.create(base+path)).timeout(Duration.ofSeconds(45)).header("Content-Type","application/json");
        if(access!=null)builder.header("Authorization","Bearer "+access);
        long start=System.nanoTime();var response=client.send(builder.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(body)).build(),HttpResponse.BodyHandlers.ofString());
        var value=response.body().isBlank()?json.createObjectNode():json.readTree(response.body());
        return new HttpResult(response.statusCode(),value,(System.nanoTime()-start)/1_000_000,response.headers().firstValue("server-timing").orElse(null));
    }
    private void save() throws Exception {json.writerWithDefaultPrettyPrinter().writeValue(REPORT_DIR.resolve(reportName+".json").toFile(),report);}
}
