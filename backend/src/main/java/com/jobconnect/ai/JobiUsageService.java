package com.jobconnect.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobconnect.common.service.DomainException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.sql.Timestamp;
import java.util.*;

@Service
@ConditionalOnProperty(prefix="jobconnect.ai",name="enabled",havingValue="true")
public class JobiUsageService {
    static final class DailyLimit extends DomainException {
        final Instant reset;
        DailyLimit(Instant reset){super(429,"Jobi đã đạt hạn mức API miễn phí trong ngày. Vui lòng quay lại ngày mai.");this.reset=reset;}
    }
    private final NamedParameterJdbcTemplate sql;private final ObjectMapper json;private final Clock clock;private final JobiAiProperties settings;
    public JobiUsageService(NamedParameterJdbcTemplate sql,ObjectMapper json,Clock clock,JobiAiProperties settings){this.sql=sql;this.json=json;this.clock=clock;this.settings=settings;}
    private String table(boolean indexing){return indexing?"ai_index_tasks":"ai_turns";}
    @Transactional public UUID reserve(UUID owner,boolean indexing,String kind){
        sql.queryForObject("SELECT pg_advisory_xact_lock(7201,1)",Map.of(),(r,n)->0);
        Instant now=clock.instant();Instant day=now.atZone(ZoneOffset.UTC).toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant();
        var p=new HashMap<String,Object>(Map.of("day",Timestamp.from(day),"minute",Timestamp.from(now.minusSeconds(60)),"kind",kind));
        String source="(SELECT model_usage FROM jobi_ai.ai_turns UNION ALL SELECT model_usage FROM jobi_ai.ai_index_tasks) t CROSS JOIN LATERAL jsonb_array_elements(t.model_usage) u";
        String family=kind.equals("CHAT")?"u->>'kind'='CHAT'":"u->>'kind' IN('QUERY_EMBED','DOCUMENT_EMBED')";
        var counts=sql.queryForMap("SELECT count(*) FILTER(WHERE (u->>'startedAt')::timestamptz>=:day AND "+family+") AS daily,count(*) FILTER(WHERE (u->>'startedAt')::timestamptz>=:minute AND "+family+") AS minute,count(*) FILTER(WHERE (u->>'startedAt')::timestamptz>=:day AND u->>'kind'='DOCUMENT_EMBED') AS documents FROM "+source+" WHERE (u->>'startedAt')::timestamptz>=LEAST(CAST(:day AS timestamptz),CAST(:minute AS timestamptz))",p);
        long daily=((Number)counts.get("daily")).longValue(),minute=((Number)counts.get("minute")).longValue();
        if(daily>=(kind.equals("CHAT")?settings.getChatCallsPerDay():settings.getEmbeddingCallsPerDay()))throw new DailyLimit(day.plus(Duration.ofDays(1)));
        if(minute>=settings.getProviderCallsPerMinute())throw new DomainException(429,"Jobi đang giới hạn tốc độ để giữ trong Free Tier. Vui lòng chờ một phút.");
        if(indexing&&((Number)counts.get("documents")).longValue()>=settings.getDocumentCallsPerDay())throw new DomainException(429,"Đã đủ hạn mức embedding nền hôm nay.");
        UUID call=UUID.randomUUID();
        try{p.put("usage",json.writeValueAsString(List.of(Map.of("callId",call,"kind",kind,"startedAt",now.toString(),"status","RESERVED"))));}catch(Exception e){throw new IllegalStateException("Cannot reserve usage");}
        p.put("id",owner);
        int rows=sql.update("UPDATE jobi_ai."+table(indexing)+" SET model_usage=model_usage||CAST(:usage AS jsonb)"+(indexing?",attempts=attempts+1":"")+" WHERE id=:id AND status='PROCESSING'",p);
        if(rows!=1)throw new DomainException(409,"Lượt xử lý không còn hoạt động.");
        return call;
    }
    @Transactional public void complete(UUID owner,boolean indexing,UUID call,String status,Integer input,Integer output){
        var p=new HashMap<String,Object>();p.put("id",owner);p.put("call",call.toString());p.put("status",status);p.put("input",input);p.put("output",output);p.put("finished",Timestamp.from(clock.instant()));
        sql.update("UPDATE jobi_ai."+table(indexing)+" SET model_usage=(SELECT COALESCE(jsonb_agg(CASE WHEN u->>'callId'=:call THEN u||jsonb_build_object('status',CAST(:status AS text),'inputTokens',CAST(:input AS integer),'outputTokens',CAST(:output AS integer),'durationMs',floor(extract(epoch FROM (CAST(:finished AS timestamptz)-(u->>'startedAt')::timestamptz))*1000)) ELSE u END),'[]'::jsonb) FROM jsonb_array_elements(model_usage) u) WHERE id=:id",p);
    }
    public Map<String,Long> statistics(){Map<String,Long> values=new LinkedHashMap<>();sql.query("SELECT u->>'kind' AS kind,count(*) AS amount FROM (SELECT model_usage FROM jobi_ai.ai_turns UNION ALL SELECT model_usage FROM jobi_ai.ai_index_tasks)t CROSS JOIN LATERAL jsonb_array_elements(t.model_usage)u GROUP BY kind",Map.of(),r->{values.put(r.getString("kind"),r.getLong("amount"));});return values;}
}
