package com.jobconnect.ai;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobconnect.ai.JobiDtos.*;
import com.jobconnect.common.service.DomainException;
import com.jobconnect.security.AuthenticatedUser;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;

@Repository
@ConditionalOnProperty(prefix="jobconnect.ai",name="enabled",havingValue="true")
public class JobiConversationRepository {
    public record StoredMessage(UUID id,String role,String content,List<AnswerBlock> blocks,List<Evidence> sources,Instant createdAt) { }
    public record StoredTurn(UUID id,UUID requestId,String status,Filters filters,boolean usedProfile,Instant deadline,List<StoredMessage> messages,String failure) { }
    public record ContextTurn(Filters filters,StoredMessage message) { }
    private final NamedParameterJdbcTemplate sql;private final ObjectMapper json;private final Clock clock;private final JobiAiProperties settings;
    private static final String ACTIVE_CANDIDATE="SELECT c.id FROM public.candidate_profiles c JOIN public.users u ON u.id=c.user_id JOIN public.roles r ON r.id=u.role_id WHERE u.id=:user AND u.is_active AND u.token_version=:version AND r.code='CANDIDATE' AND r.id=1";
    public JobiConversationRepository(NamedParameterJdbcTemplate sql,ObjectMapper json,Clock clock,JobiAiProperties settings){this.sql=sql;this.json=json;this.clock=clock;this.settings=settings;}
    public UUID candidate(AuthenticatedUser principal){
        var parameters=authorizationParameters(principal);
        var result=sql.queryForList(ACTIVE_CANDIDATE,parameters,UUID.class);
        return result.stream().findFirst().orElseThrow(()->new DomainException(401,"Tài khoản hoặc phiên đăng nhập không còn hợp lệ."));
    }
    private Map<String,Object> authorizationParameters(AuthenticatedUser principal){
        if(principal==null)throw new DomainException(401,"Vui lòng đăng nhập để sử dụng Jobi.");
        if(!"CANDIDATE".equals(principal.getRole()))throw new DomainException(403,"Jobi chỉ dành cho ứng viên.");
        return new HashMap<>(Map.of("user",principal.getId(),"version",principal.getTokenVersion()));
    }
    private Timestamp cutoff(){return Timestamp.from(clock.instant().minus(Duration.ofDays(30)));}
    private Map<String,Object> owner(UUID candidate,UUID conversation){return new HashMap<>(Map.of("candidate",candidate,"conversation",conversation,"cutoff",cutoff()));}
    private void requireOwned(UUID candidate,UUID conversation,boolean lock){
        var found=sql.queryForList("SELECT id FROM jobi_ai.ai_conversations WHERE id=:conversation AND candidate_id=:candidate AND updated_at>:cutoff"+(lock?" FOR UPDATE":""),owner(candidate,conversation),UUID.class);
        if(found.isEmpty())throw new DomainException(404,"Không tìm thấy cuộc trò chuyện.");
    }
    @Transactional public Conversation create(UUID candidate){
        UUID id=UUID.randomUUID();Instant now=clock.instant();
        sql.update("INSERT INTO jobi_ai.ai_conversations(id,candidate_id,title,created_at,updated_at) VALUES(:id,:candidate,'Cuộc trò chuyện mới',:now,:now)",Map.of("id",id,"candidate",candidate,"now",Timestamp.from(now)));
        return new Conversation(id,"Cuộc trò chuyện mới",now,now);
    }
    public Page<Conversation> list(UUID candidate,int page,int size){
        var p=new HashMap<String,Object>(Map.of("candidate",candidate,"cutoff",cutoff(),"offset",page*size,"size",size));
        Long count=sql.queryForObject("SELECT count(*) FROM jobi_ai.ai_conversations WHERE candidate_id=:candidate AND updated_at>:cutoff",p,Long.class);
        var content=sql.query("SELECT id,title,created_at,updated_at FROM jobi_ai.ai_conversations WHERE candidate_id=:candidate AND updated_at>:cutoff ORDER BY updated_at DESC,id LIMIT :size OFFSET :offset",p,(r,n)->new Conversation(r.getObject(1,UUID.class),r.getString(2),r.getTimestamp(3).toInstant(),r.getTimestamp(4).toInstant()));
        return new Page<>(content,page,size,count,(int)((count+size-1)/size));
    }
    @Transactional public StartedTurn begin(UUID candidate,UUID conversation,ChatRequest request){
        var locking=owner(candidate,conversation);
        var owned=sql.queryForList("WITH guard AS MATERIALIZED (SELECT pg_advisory_xact_lock(7202,hashtext(CAST(:candidate AS text)))) SELECT c.id FROM guard CROSS JOIN jobi_ai.ai_conversations c WHERE c.id=:conversation AND c.candidate_id=:candidate AND c.updated_at>:cutoff FOR UPDATE OF c",locking,UUID.class);
        if(owned.isEmpty())throw new DomainException(404,"Không tìm thấy cuộc trò chuyện.");
        // Read turn/quota in subsequent statements so snapshots are fresh after waiting for the advisory lock.
        String hash=JobiText.hash(encode(request));var p=owner(candidate,conversation);p.put("request",request.clientRequestId());
        Instant now=clock.instant();p.put("now",Timestamp.from(now));
        p.put("day",Timestamp.from(now.atZone(ZoneOffset.UTC).toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant()));
        p.put("minute",Timestamp.from(now.minusSeconds(60)));
        var counts=sql.queryForMap("""
            WITH expired AS (UPDATE jobi_ai.ai_turns SET status='FAILED',finished_at=:now,failure_code='TIMEOUT'
              WHERE candidate_id=:candidate AND status='PROCESSING' AND deadline_at<=:now)
            SELECT previous.*,limits.* FROM (
            SELECT count(*) FILTER(WHERE started_at>=:day) AS daily,count(*) FILTER(WHERE started_at>=:minute) AS minute,
              count(*) FILTER(WHERE status='PROCESSING' AND deadline_at>:now) AS active,
              count(*) FILTER(WHERE status='PROCESSING' AND deadline_at>:now AND conversation_id=:conversation) AS current
            FROM jobi_ai.ai_turns WHERE candidate_id=:candidate
              AND (started_at>=LEAST(CAST(:day AS timestamptz),CAST(:minute AS timestamptz)) OR status='PROCESSING')
            ) limits LEFT JOIN (
                SELECT id,request_hash,status,deadline_at FROM jobi_ai.ai_turns
                WHERE candidate_id=:candidate AND conversation_id=:conversation AND client_request_id=:request
            ) previous ON true
            """,p);
        if(counts.get("id") instanceof UUID previous){
            if(!hash.equals(counts.get("request_hash")))throw new DomainException(409,"Mã gửi tin đã được dùng cho nội dung khác.");
            if("PROCESSING".equals(counts.get("status")))throw new DomainException(409,"Câu hỏi đang được xử lý. Hãy chờ hoặc tải lại kết quả.");
            return new StartedTurn(previous,candidate,conversation,request.clientRequestId(),((Timestamp)counts.get("deadline_at")).toInstant(),true);
        }
        long daily=((Number)counts.get("daily")).longValue();
        if(daily>=settings.getTurnsPerDay())throw new DomainException(429,"Bạn đã dùng đủ "+settings.getTurnsPerDay()+" câu hỏi hôm nay. Vui lòng quay lại ngày mai.");
        long minute=((Number)counts.get("minute")).longValue();
        if(minute>=5)throw new DomainException(429,"Bạn gửi tin quá nhanh. Vui lòng chờ một phút.");
        long active=((Number)counts.get("active")).longValue();
        if(active>=2)throw new DomainException(429,"Bạn đang có hai câu hỏi được xử lý. Vui lòng chờ.");
        long current=((Number)counts.get("current")).longValue();
        if(current>0)throw new DomainException(409,"Cuộc trò chuyện này đang xử lý câu hỏi trước.");
        UUID turn=UUID.randomUUID();Instant deadline=now.plusSeconds(settings.getRequestTimeoutSeconds());p.put("id",turn);p.put("hash",hash);p.put("deadline",Timestamp.from(deadline));
        p.put("message",UUID.randomUUID());p.put("content",request.content().strip());
        p.put("title",JobiText.limitBytes(JobiText.clean(request.content()),140));
        sql.update("""
            WITH numbered AS (
              UPDATE jobi_ai.ai_conversations SET next_turn_no=next_turn_no+1,updated_at=:now,
                title=CASE WHEN next_turn_no=1 THEN :title ELSE title END
              WHERE id=:conversation RETURNING next_turn_no-1 AS turn_no
            ), inserted AS (
              INSERT INTO jobi_ai.ai_turns(id,candidate_id,conversation_id,turn_no,client_request_id,request_hash,status,profile_context_used,started_at,deadline_at)
              SELECT :id,:candidate,:conversation,turn_no,:request,:hash,'PROCESSING',false,:now,:deadline FROM numbered RETURNING id
            ) INSERT INTO jobi_ai.ai_messages(id,turn_id,role,content,created_at)
              SELECT :message,id,'USER',:content,:now FROM inserted
            """,p);
        return new StartedTurn(turn,candidate,conversation,request.clientRequestId(),deadline,false);
    }
    private void lockCandidate(UUID candidate){sql.queryForObject("SELECT pg_advisory_xact_lock(7202,hashtext(:candidate))",Map.of("candidate",candidate.toString()),(r,n)->0);}
    @Transactional public void complete(AuthenticatedUser user,StartedTurn turn,String content,List<AnswerBlock> blocks,List<Evidence> sources,Filters filters){
        persistTurn(user,turn,content,blocks,sources,filters);
    }
    @Transactional public StoredTurn completeAndRead(AuthenticatedUser user,StartedTurn turn,String content,List<AnswerBlock> blocks,List<Evidence> sources,Filters filters){
        return persistTurn(user,turn,content,blocks,sources,filters);
    }
    private StoredTurn persistTurn(AuthenticatedUser user,StartedTurn turn,String content,List<AnswerBlock> blocks,List<Evidence> sources,Filters filters){
        var p=authorizationParameters(user);
        Instant now=clock.instant();p.putAll(Map.of("turn",turn.id(),"candidate",turn.candidateId(),"now",Timestamp.from(now),"filters",encode(filters)));
        p.put("message",UUID.randomUUID());p.put("content",content);p.put("blocks",encode(blocks));p.put("sources",encode(sources));
        return sql.queryForObject("WITH authorized AS ("+ACTIVE_CANDIDATE+" AND c.id=:candidate),"+"""
            completed AS (
              UPDATE jobi_ai.ai_turns SET status='COMPLETED',finished_at=:now,filters=CAST(:filters AS jsonb)
              WHERE id=:turn AND candidate_id=:candidate AND status='PROCESSING' AND conversation_id IS NOT NULL AND deadline_at>:now
                AND EXISTS(SELECT 1 FROM authorized)
              RETURNING id,profile_context_used
            ), inserted AS (
              INSERT INTO jobi_ai.ai_messages(id,turn_id,role,content,answer_blocks,grounding,created_at)
              SELECT :message,id,'ASSISTANT',:content,CAST(:blocks AS jsonb),CAST(:sources AS jsonb),:now FROM completed
              RETURNING id,created_at
            ) SELECT EXISTS(SELECT 1 FROM authorized) AS allowed,(SELECT count(*) FROM inserted) AS written,
              u.id AS user_message_id,u.content AS user_content,u.created_at AS user_created_at,
              a.id AS assistant_message_id,a.created_at AS assistant_created_at,c.profile_context_used
            FROM (SELECT 1) seed
              LEFT JOIN jobi_ai.ai_messages u ON u.turn_id=:turn AND u.role='USER'
              LEFT JOIN inserted a ON true LEFT JOIN completed c ON true
            """,p,(r,n)->{
              if(!r.getBoolean("allowed"))throw new DomainException(401,"Phiên đăng nhập đã thay đổi.");
              if(r.getInt("written")!=1||r.getObject("user_message_id")==null)throw new DomainException(409,"Lượt trò chuyện đã kết thúc hoặc bị xóa.");
              var input=new StoredMessage(r.getObject("user_message_id",UUID.class),"USER",r.getString("user_content"),List.of(),List.of(),r.getTimestamp("user_created_at").toInstant());
              var output=new StoredMessage(r.getObject("assistant_message_id",UUID.class),"ASSISTANT",content,blocks,sources,r.getTimestamp("assistant_created_at").toInstant());
              return new StoredTurn(turn.id(),turn.requestId(),"COMPLETED",filters,r.getBoolean("profile_context_used"),turn.deadline(),List.of(input,output),null);
            });
    }
    @Transactional public void fail(UUID turn,String code){sql.update("UPDATE jobi_ai.ai_turns SET status='FAILED',finished_at=:now,failure_code=:code WHERE id=:id AND status='PROCESSING'",Map.of("id",turn,"now",Timestamp.from(clock.instant()),"code",code));}
    @Transactional public void profileUsed(UUID turn,UUID candidate){sql.update("UPDATE jobi_ai.ai_turns SET profile_context_used=true WHERE id=:turn AND candidate_id=:candidate AND status='PROCESSING'",Map.of("turn",turn,"candidate",candidate));}
    @Transactional public StoredTurn turn(UUID candidate,UUID conversation,UUID request){
        requireOwned(candidate,conversation,false);var p=owner(candidate,conversation);p.put("request",request);
        p.put("now",Timestamp.from(clock.instant()));
        sql.update("UPDATE jobi_ai.ai_turns SET status='FAILED',finished_at=:now,failure_code='TIMEOUT' WHERE conversation_id=:conversation AND client_request_id=:request AND candidate_id=:candidate AND status='PROCESSING' AND deadline_at<=:now",p);
        var rows=sql.query("SELECT * FROM jobi_ai.ai_turns WHERE conversation_id=:conversation AND client_request_id=:request AND candidate_id=:candidate AND started_at>:cutoff",p,(r,n)->new StoredTurn(r.getObject("id",UUID.class),r.getObject("client_request_id",UUID.class),r.getString("status"),decode(r.getString("filters"),Filters.class),r.getBoolean("profile_context_used"),r.getTimestamp("deadline_at").toInstant(),List.of(),r.getString("failure_code")));
        if(rows.isEmpty())throw new DomainException(404,"Không tìm thấy lượt trò chuyện.");
        var value=rows.get(0);var messages=sql.query("SELECT * FROM jobi_ai.ai_messages WHERE turn_id=:turn ORDER BY CASE role WHEN 'USER' THEN 0 ELSE 1 END",Map.of("turn",value.id()),this::message);
        return new StoredTurn(value.id(),value.requestId(),value.status(),value.filters(),value.usedProfile(),value.deadline(),messages,value.failure());
    }
    public Page<StoredMessage> messages(UUID candidate,UUID conversation,int page,int size){
        requireOwned(candidate,conversation,false);var p=owner(candidate,conversation);p.put("size",size);p.put("offset",page*size);
        Long total=sql.queryForObject("SELECT count(*) FROM jobi_ai.ai_messages m JOIN jobi_ai.ai_turns t ON t.id=m.turn_id WHERE t.conversation_id=:conversation AND t.candidate_id=:candidate AND t.started_at>:cutoff",p,Long.class);
        var messages=sql.query("SELECT m.* FROM jobi_ai.ai_messages m JOIN jobi_ai.ai_turns t ON t.id=m.turn_id WHERE t.conversation_id=:conversation AND t.candidate_id=:candidate AND t.started_at>:cutoff ORDER BY t.turn_no,CASE m.role WHEN 'USER' THEN 0 ELSE 1 END LIMIT :size OFFSET :offset",p,this::message);
        return new Page<>(messages,page,size,total,(int)((total+size-1)/size));
    }
    // An owned conversation with no history yields a single null row. An inaccessible one yields none.
    private static final String HISTORY_FROM="""
        FROM jobi_ai.ai_conversations c LEFT JOIN jobi_ai.ai_turns t
          ON t.conversation_id=c.id AND t.candidate_id=c.candidate_id AND t.started_at>:cutoff AND t.status='COMPLETED'
        LEFT JOIN jobi_ai.ai_messages m ON m.turn_id=t.id
        """;
    private static final String OWNED_HISTORY="""
        WHERE c.id=:conversation AND c.candidate_id=:candidate AND c.updated_at>:cutoff
        ORDER BY t.turn_no DESC
        """;
    public List<Map<String,String>> recent(UUID candidate,UUID conversation){
        var history=sql.query("SELECT m.role,m.content "+HISTORY_FROM+OWNED_HISTORY+",CASE m.role WHEN 'USER' THEN 1 ELSE 0 END LIMIT 12",
                owner(candidate,conversation),(r,n)->r.getString(1)==null?null:Map.of("role",r.getString(1),"content",JobiText.limitBytes(JobiText.clean(r.getString(2)),650)));
        if(history.isEmpty())throw new DomainException(404,"Không tìm thấy cuộc trò chuyện.");
        history.removeIf(Objects::isNull);
        var result=new ArrayList<>(history.stream().filter(m->!JobiText.injection(m.get("content"))).toList());Collections.reverse(result);return result;
    }
    public Optional<ContextTurn> latestContext(UUID candidate,UUID conversation){
        var rows=sql.query("SELECT m.*,t.filters::text AS context_filters "+HISTORY_FROM+" AND m.role='ASSISTANT' "+OWNED_HISTORY+" LIMIT 1",
                owner(candidate,conversation),(r,n)->r.getObject("id")==null?null:new ContextTurn(decode(r.getString("context_filters"),Filters.class),message(r,n)));
        if(rows.isEmpty())throw new DomainException(404,"Không tìm thấy cuộc trò chuyện.");
        return Optional.ofNullable(rows.get(0));
    }
    public Filters lastFilters(UUID candidate,UUID conversation){return sql.query("SELECT filters::text FROM jobi_ai.ai_turns WHERE conversation_id=:conversation AND candidate_id=:candidate AND status='COMPLETED' AND started_at>:cutoff AND jsonb_strip_nulls(filters) NOT IN('{}'::jsonb,'{\"skillIds\":[]}'::jsonb) ORDER BY turn_no DESC LIMIT 1",owner(candidate,conversation),(r,n)->decode(r.getString(1),Filters.class)).stream().findFirst().orElse(Filters.empty());}
    public List<UUID> previousJobIds(UUID candidate,UUID conversation){return sql.query("SELECT m.grounding::text FROM jobi_ai.ai_messages m JOIN jobi_ai.ai_turns t ON t.id=m.turn_id WHERE t.conversation_id=:conversation AND t.candidate_id=:candidate AND t.started_at>:cutoff AND m.role='ASSISTANT' AND m.grounding<>'[]'::jsonb ORDER BY t.turn_no DESC LIMIT 1",owner(candidate,conversation),(r,n)->this.<List<Evidence>>decodeList(r.getString(1),new TypeReference<List<Evidence>>(){})).stream().findFirst().orElse(List.of()).stream().map(Evidence::jobId).distinct().limit(3).toList();}
    @Transactional public void delete(UUID candidate,UUID conversation){lockCandidate(candidate);requireOwned(candidate,conversation,true);deleteOwned(candidate,conversation);}
    @Transactional public void deleteAll(UUID candidate){lockCandidate(candidate);for(UUID id:sql.queryForList("SELECT id FROM jobi_ai.ai_conversations WHERE candidate_id=:candidate ORDER BY id FOR UPDATE",Map.of("candidate",candidate),UUID.class))deleteOwned(candidate,id);}
    private void deleteOwned(UUID candidate,UUID conversation){
        var p=owner(candidate,conversation);p.put("now",Timestamp.from(clock.instant()));
        sql.queryForList("SELECT id FROM jobi_ai.ai_turns WHERE conversation_id=:conversation AND candidate_id=:candidate ORDER BY id FOR UPDATE",p,UUID.class);
        sql.update("DELETE FROM jobi_ai.ai_messages WHERE turn_id IN(SELECT id FROM jobi_ai.ai_turns WHERE conversation_id=:conversation AND candidate_id=:candidate)",p);
        sql.update("UPDATE jobi_ai.ai_turns SET conversation_id=NULL,request_hash=NULL,filters='{}'::jsonb,status=CASE WHEN status='PROCESSING' THEN 'FAILED' ELSE status END,finished_at=COALESCE(finished_at,:now),failure_code=CASE WHEN status='PROCESSING' THEN 'HISTORY_DELETED' ELSE failure_code END WHERE conversation_id=:conversation AND candidate_id=:candidate",p);
        sql.update("DELETE FROM jobi_ai.ai_conversations WHERE id=:conversation AND candidate_id=:candidate",p);
    }
    @Transactional public void retention(){
        var p=Map.of("cutoff",cutoff(),"now",Timestamp.from(clock.instant()));
        sql.update("UPDATE jobi_ai.ai_turns SET status='FAILED',finished_at=:now,failure_code='TIMEOUT' WHERE status='PROCESSING' AND deadline_at<=:now",p);
        var expired=sql.query("SELECT id,candidate_id FROM jobi_ai.ai_conversations WHERE updated_at<=:cutoff ORDER BY id LIMIT 50 FOR UPDATE SKIP LOCKED",p,(r,n)->List.of(r.getObject(1,UUID.class),r.getObject(2,UUID.class)));
        for(var row:expired)deleteOwned(row.get(1),row.get(0));
        sql.update("DELETE FROM jobi_ai.ai_turns WHERE id IN(SELECT id FROM jobi_ai.ai_turns WHERE status IN('COMPLETED','FAILED') AND started_at<=:cutoff LIMIT 1000)",p);
        sql.update("DELETE FROM jobi_ai.ai_index_tasks WHERE id IN(SELECT id FROM jobi_ai.ai_index_tasks WHERE status IN('COMPLETED','FAILED','SKIPPED') AND updated_at<:cutoff LIMIT 1000)",p);
    }
    private StoredMessage message(java.sql.ResultSet r,int n)throws java.sql.SQLException{return new StoredMessage(r.getObject("id",UUID.class),r.getString("role"),r.getString("content"),decodeList(r.getString("answer_blocks"),new TypeReference<List<AnswerBlock>>(){}),decodeList(r.getString("grounding"),new TypeReference<List<Evidence>>(){}),r.getTimestamp("created_at").toInstant());}
    private String encode(Object value){try{return json.writeValueAsString(value);}catch(Exception e){throw new IllegalArgumentException("Invalid chat payload");}}
    private <T>T decode(String text,Class<T> type){try{return json.readValue(text,type);}catch(Exception e){throw new IllegalStateException("Invalid stored chat metadata");}}
    private <T>T decodeList(String text,TypeReference<T> type){try{return json.readValue(text,type);}catch(Exception e){throw new IllegalStateException("Invalid stored message metadata");}}
}
