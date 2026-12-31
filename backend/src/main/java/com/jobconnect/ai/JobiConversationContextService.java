package com.jobconnect.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobconnect.ai.JobiDtos.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.*;

/** Private, versioned context in existing message JSONB; never a shared cache or a source of Job facts. */
@Service
@ConditionalOnProperty(prefix="jobconnect.ai", name="enabled", havingValue="true")
public class JobiConversationContextService {
    public static final String BLOCK="SEARCH_CONTEXT";
    public record State(int version, Filters filters, String query, List<String> keywords,
                        List<Evidence> results, UUID selectedJobId, BigDecimal salaryAbove) {
        public List<UUID> ids(){return results.stream().map(Evidence::jobId).toList();}
    }
    private final JobiConversationRepository conversations;
    private final ObjectMapper json;

    public JobiConversationContextService(JobiConversationRepository conversations,ObjectMapper json){
        this.conversations=conversations;this.json=json;
    }
    public Optional<State> load(UUID candidate,UUID conversation){
        return conversations.latestContext(candidate,conversation).flatMap(this::decode);
    }
    Optional<State> decode(JobiConversationRepository.ContextTurn turn){
        if(turn.message().blocks().stream().anyMatch(b->BLOCK.equals(b.type())))return readState(turn.message(),json);
        // Older messages: only the latest completed answer may provide context, never a previous topic.
        var sources=turn.message().sources();
        if(sources.isEmpty()&&empty(turn.filters()))return Optional.empty();
        var byId=new LinkedHashMap<UUID,Evidence>();sources.forEach(e->byId.put(e.jobId(),e));
        var ordered=new LinkedHashSet<UUID>();
        turn.message().blocks().stream().filter(b->"JOB_FIELD".equals(b.type())&&byId.containsKey(b.resourceId())).forEach(b->ordered.add(b.resourceId()));
        sources.forEach(e->ordered.add(e.jobId()));
        return Optional.of(new State(1,turn.filters(),Objects.toString(turn.filters().q(),""),List.of(),
                ordered.stream().limit(20).map(byId::get).toList(),null,null));
    }
    static Optional<State> readState(JobiConversationRepository.StoredMessage message,ObjectMapper json){
        for(var block:message.blocks())if(BLOCK.equals(block.type())){
            if(!"v1".equals(block.field()))return Optional.empty();
            try{
                State value=json.readValue(block.text(),State.class);
                if(value.version()!=1||value.filters()==null||value.query()==null||value.query().length()>2000
                        ||value.keywords()==null||value.keywords().size()>20||value.results()==null||value.results().size()>20
                        ||value.results().stream().anyMatch(e->e==null||e.jobId()==null||e.fingerprint()==null||!e.fingerprint().matches("[a-f0-9]{64}"))
                        ||new HashSet<>(value.ids()).size()!=value.results().size()
                        ||value.selectedJobId()!=null&&!value.ids().contains(value.selectedJobId()))return Optional.empty();
                return Optional.of(value);
            }catch(Exception invalid){return Optional.empty();}
        }
        return Optional.empty();
    }
    public AnswerBlock block(State state){
        try{return new AnswerBlock(BLOCK,null,"v1",null,json.writeValueAsString(state));}
        catch(Exception invalid){throw new IllegalStateException("Cannot encode private search context");}
    }
    public State results(State plan,List<Evidence> sources,boolean detail,UUID selected){
        return new State(1,plan.filters(),plan.query(),plan.keywords(),detail?plan.results():List.copyOf(sources),
                detail?selected:null,plan.salaryAbove());
    }
    private boolean empty(Filters f){
        return f.q()==null&&f.categoryId()==null&&f.companyId()==null&&f.location()==null&&f.employmentType()==null
                &&f.workplaceType()==null&&f.salaryMin()==null&&f.salaryMax()==null&&f.currency()==null
                &&(f.skillIds()==null||f.skillIds().isEmpty());
    }
}
