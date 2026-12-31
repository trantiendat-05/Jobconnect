package com.jobconnect.ai;

import com.fasterxml.jackson.databind.*;
import com.jobconnect.ai.JobiDtos.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import java.sql.*;
import java.time.*;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Actual current corpus, SELECT-only transaction. No application startup, worker or Gemini calls. */
@EnabledIfEnvironmentVariable(named="JOBI_SEARCH_READONLY",matches="true")
class JobiSearchReadOnlyTest {
    @Test void checksTheCurrentCorpusAndRankingWithoutSpendingProviderQuota() throws Exception {
        var env=AiTestEnvironment.load();var options=new Properties();
        options.setProperty("user",AiTestEnvironment.required(env,"SUPABASE_DB_USERNAME"));
        options.setProperty("password",AiTestEnvironment.required(env,"SUPABASE_DB_PASSWORD"));
        options.setProperty("options","-c default_transaction_read_only=on");
        options.setProperty("connectTimeout","10");options.setProperty("socketTimeout","20");
        try(var connection=DriverManager.getConnection(AiTestEnvironment.required(env,"SUPABASE_DB_URL"),options)){
            connection.setReadOnly(true);connection.setAutoCommit(false);
            try {
                var jdbc=new JdbcTemplate(new SingleConnectionDataSource(connection,true));jdbc.setQueryTimeout(15);
                assertEquals("on",jdbc.queryForObject("SHOW transaction_read_only",String.class));
                var json=new ObjectMapper().findAndRegisterModules().disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
                var sql=new NamedParameterJdbcTemplate(jdbc);var knowledge=new JobiKnowledgeRepository(sql,json);
                var clock=Clock.systemUTC();var docs=new JobiDocumentBuilder(json);
                var provider=mock(JobiProviderGateway.class);var index=mock(JobiIndexRepository.class);
                when(provider.embed(any(),anyBoolean(),anyList(),any())).thenThrow(new com.jobconnect.common.service.DomainException(429,"Test SQL-only"));
                var rag=new JobiRagService(knowledge,docs,index,provider,new JobiAiProperties(),clock);
                var planner=new JobiQueryPlanner(rag,knowledge,docs,clock);
                var router=new JobiFastIntentRouter(knowledge,clock);var intents=new JobiIntentService(provider);
                var rows=new ArrayList<Map<String,Object>>();
                record Input(String question,String query,List<String> keywords,String city,List<String> skills) { }
                var inputs=List.of(
                    new Input("Tìm việc Java tại Hà Nội","Java",List.of("Java"),"Hà Nội",List.of()),
                    new Input("Tìm việc Java Backend Fresher tại Đà Nẵng","Java Backend Fresher",List.of("Java","Backend","Fresher"),"Đà Nẵng",List.of()),
                    new Input("Tìm việc React tại TP.HCM","React",List.of("React"),"TP.HCM",List.of()),
                    new Input("Tìm việc kiểm thử phần mềm","kiểm thử phần mềm",List.of("kiểm thử","phần mềm"),null,List.of()),
                    new Input("Tìm việc lương trên 10 triệu","",List.of(),null,List.of()),
                    new Input("Tìm việc kế toán không yêu cầu kinh nghiệm","kế toán không yêu cầu kinh nghiệm",List.of("kế toán","không yêu cầu kinh nghiệm"),null,List.of()),
                    new Input("Chỉ lấy công việc tại Hà Nội","Java",List.of("Java"),"Hà Nội",List.of()),
                    new Input("Tìm việc Java tại Trường Sa","Java",List.of("Java"),"Trường Sa",List.of()));
                JobiConversationContextService.State prior=null;
                for(var input:inputs){
                    var fast=router.route(input.question());
                    Intent parsed=fast.map(JobiFastIntentRouter.Decision::intent).orElseGet(()->new Intent("JOB_SEARCH",input.query(),input.keywords(),input.city(),null,null,input.skills(),null,null,null,null,null,false));
                    Filters filters=fast.map(JobiFastIntentRouter.Decision::filters).orElse(Filters.empty());
                    if(input.question().contains("10 triệu"))filters=new Filters(null,null,null,null,null,null,new java.math.BigDecimal("10000000"),null,"VND",List.of());
                    var contextual=planner.local(input.question());
                    var plan=contextual.isPresent()?planner.plan(input.question(),null,contextual.get(),Optional.ofNullable(prior)):
                        planner.plan(input.question(),filters,intents.fast(parsed),Optional.empty(),fast.isPresent());
                    if(input.question().equals("Tìm việc Java tại Hà Nội"))prior=plan.state();
                    assertNull(plan.clarification());
                    var turn=new StartedTurn(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),clock.instant().plusSeconds(25),false);
                    var result=plan.state().salaryAbove()==null?rag.retrieve(turn,plan.state().query(),plan.state().keywords(),plan.state().filters(),null):
                        rag.retrieveRelative(turn,plan.state().query(),plan.state().keywords(),plan.state().filters(),plan.state().salaryAbove());
                    var row=new LinkedHashMap<String,Object>();row.put("question",input.question());row.put("intentSource",fast.isPresent()?"ACTUAL_LOCAL_ROUTER":"EXPECTED_PARSED_INTENT_NOT_LIVE_GEMINI");
                    if(contextual.isPresent())row.put("intentSource","ACTUAL_LOCAL_CONTEXT");
                    row.put("keywords",plan.state().keywords());row.put("filters",plan.state().filters());row.put("status",result.status());row.put("warnings",result.warnings());
                    row.put("jobs",result.jobs().stream().map(j->Map.of("id",j.id(),"title",j.title(),"city",j.location(),"requirements",j.requirements(),"skills",j.skills())).toList());rows.add(row);
                    var stored=new JobiConversationRepository.StoredMessage(UUID.randomUUID(),"ASSISTANT","",
                        List.of(new JobiConversationContextService(mock(JobiConversationRepository.class),json).block(plan.state()),
                        new AnswerBlock("SEARCH_STATE",null,result.status().name(),null,null)),List.of(),Instant.now());
                    row.put("presentation",new JobiAnswerAssembler(knowledge,docs,clock).hydrate(stored,new ProfileContext(List.of(),null)).presentation());
                    row.put("introduction",JobiFallbackService.introduction(result.status(),result.jobs().size(),plan.state()));
                    if("search-after".equals(System.getenv("JOBI_SEARCH_REPORT"))&&input.question().equals("Tìm việc Java tại Hà Nội")){
                        assertFalse(result.jobs().isEmpty());
                        assertTrue(JobiSearchRanker.contains(result.jobs().get(0).title(),"Java"));
                        assertTrue(result.jobs().stream().anyMatch(j->JobiSearchRanker.contains(j.title(),"kiểm thử")));
                    }
                    assertTrue(result.jobs().stream().allMatch(j->j.isPublic(clock.instant())));
                    assertTrue(result.jobs().stream().allMatch(j->new JobiSearchRanker().matches(j,plan.state().filters(),plan.state().salaryAbove(),clock.instant())));
                }
                var report=new LinkedHashMap<String,Object>();report.put("checkedAt",Instant.now());report.put("readOnly",true);report.put("geminiCalls",0);report.put("cases",rows);
                var catalog=knowledge.catalogTerms().stream().filter(n->n.kind().equals("skill")).limit(3).toList();
                var explicit=new Filters(null,null,null,null,null,null,null,null,null,catalog.stream().map(JobiKnowledgeRepository.CatalogTerm::id).toList());
                var state=new JobiConversationContextService.State(1,explicit,"",List.of(),List.of(),null,null);
                var stored=new JobiConversationRepository.StoredMessage(UUID.randomUUID(),"ASSISTANT","",
                    List.of(new JobiConversationContextService(mock(JobiConversationRepository.class),json).block(state)),List.of(),Instant.now());
                var criteria=new JobiAnswerAssembler(knowledge,docs,clock).hydrate(stored,new ProfileContext(List.of(),null)).presentation().criteria();
                assertEquals(String.join(", ",knowledge.criterionNames(explicit.skillIds(),List.of()).stream().map(JobiKnowledgeRepository.CatalogTerm::name).distinct().toList()),
                    criteria.stream().filter(c->"SKILLS".equals(c.key())).findFirst().orElseThrow().value());
                report.put("realCatalogSkillChips",criteria);
                report.put("queue",jdbc.queryForList("SELECT status,count(*) FROM jobi_ai.ai_index_tasks WHERE status IN ('PENDING','PROCESSING','RETRY','FAILED') GROUP BY status"));
                report.put("usage",jdbc.queryForList("SELECT u->>'kind' AS kind,count(*) FROM (SELECT model_usage FROM jobi_ai.ai_turns UNION ALL SELECT model_usage FROM jobi_ai.ai_index_tasks)t CROSS JOIN LATERAL jsonb_array_elements(t.model_usage)u WHERE (u->>'startedAt')::timestamptz>=date_trunc('day',now() AT TIME ZONE 'UTC') AT TIME ZONE 'UTC' GROUP BY 1"));
                String name=System.getenv().getOrDefault("JOBI_SEARCH_REPORT","search-review");
                if(!name.matches("[a-z0-9-]+"))throw new IllegalArgumentException();
                Files.createDirectories(Path.of(".ai-reports"));
                json.writerWithDefaultPrettyPrinter().writeValue(Path.of(".ai-reports/"+name+".json").toFile(),report);
                System.out.println("READONLY SEARCH: "+rows.size()+" cases; 0 real provider calls.");
            }finally{connection.rollback();}
        }catch(SQLException error){fail("Read-only search unavailable; SQLState="+error.getSQLState());}
    }
}
