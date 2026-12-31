package com.jobconnect.ai;

import com.jobconnect.ai.JobiDtos.*;
import com.jobconnect.common.service.DomainException;
import com.jobconnect.security.AuthenticatedUser;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import java.time.Clock;
import java.util.*;
import java.util.stream.Collectors;

@Service
@ConditionalOnProperty(prefix="jobconnect.ai",name="enabled",havingValue="true")
public class JobiChatService {
    private JobiFastIntentRouter fastRouter;
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    public void setFastRouter(JobiFastIntentRouter router){this.fastRouter=router;}
    private final JobiConversationRepository conversations;private final JobiKnowledgeRepository knowledge;private final JobiRagService rag;private final JobiProviderGateway provider;private final JobiAnswerAssembler answers;private final JobiIntentService intents;private final JobiConversationContextService contexts;private final JobiQueryPlanner planner;private final Clock clock;
    public JobiChatService(JobiConversationRepository conversations,JobiKnowledgeRepository knowledge,JobiRagService rag,JobiProviderGateway provider,JobiAnswerAssembler answers,JobiIntentService intents,JobiConversationContextService contexts,JobiQueryPlanner planner,Clock clock){this.conversations=conversations;this.knowledge=knowledge;this.rag=rag;this.provider=provider;this.answers=answers;this.intents=intents;this.contexts=contexts;this.planner=planner;this.clock=clock;}
    public Conversation create(AuthenticatedUser user){return conversations.create(conversations.candidate(user));}
    public Page<Conversation> list(AuthenticatedUser user,int page,int size){return conversations.list(conversations.candidate(user),page,size);}
    public void delete(AuthenticatedUser user,UUID id){conversations.delete(conversations.candidate(user),id);}
    public void deleteAll(AuthenticatedUser user){conversations.deleteAll(conversations.candidate(user));}
    public Page<Message> messages(AuthenticatedUser user,UUID conversation,int page,int size){
        UUID candidate=conversations.candidate(user);var stored=conversations.messages(candidate,conversation,page,size);
        return new Page<>(answers.hydrateAll(stored.content(),new ProfileContext(List.of(),null)),page,size,stored.totalElements(),stored.totalPages());
    }
    public Turn getTurn(AuthenticatedUser user,UUID conversation,UUID request){
        UUID candidate=conversations.candidate(user);var stored=conversations.turn(candidate,conversation,request);
        return response(stored,candidate);
    }
    private Turn response(com.jobconnect.ai.JobiConversationRepository.StoredTurn stored,UUID candidate){
        ProfileContext profile=stored.usedProfile()?knowledge.profile(candidate):new ProfileContext(List.of(),null);
        var messages=answers.hydrateAll(stored.messages(),profile);
        var notices=messages.stream().filter(m->"ASSISTANT".equals(m.role())).flatMap(m->m.answerBlocks().stream()).filter(b->"NOTICE".equals(b.type())).map(AnswerBlock::text).toList();
        return new Turn(stored.id(),stored.requestId(),stored.status(),messages.stream().filter(m->"USER".equals(m.role())).findFirst().orElse(null),messages.stream().filter(m->"ASSISTANT".equals(m.role())).findFirst().orElse(null),stored.filters(),stored.usedProfile(),clock.instant(),stored.failure()==null?notices:List.of("Lượt xử lý đã kết thúc: "+stored.failure()));
    }
    public Turn send(AuthenticatedUser user,UUID conversation,ChatRequest request){
        UUID candidate=JobiPerformance.measure("candidate",()->conversations.candidate(user));
        if(request.content()==null||request.content().isBlank()||request.content().length()>2000||request.clientRequestId()==null)throw new DomainException(400,"Nội dung câu hỏi không hợp lệ.");
        if(request.compareJobIds()!=null&&(request.compareJobIds().size()<2||request.compareJobIds().size()>3||request.compareJobIds().stream().anyMatch(Objects::isNull)||new HashSet<>(request.compareJobIds()).size()!=request.compareJobIds().size()))throw new DomainException(400,"Chỉ so sánh từ hai đến ba việc làm khác nhau.");
        StartedTurn turn=JobiPerformance.measure("accept",()->conversations.begin(candidate,conversation,request));if(turn.replay())return getTurn(user,conversation,request.clientRequestId());
        try{
            String question=JobiText.clean(request.content());
            if(JobiText.injection(request.content()))return finish(user,turn,"Mình không thể tiết lộ thông tin nội bộ hoặc bỏ qua quy tắc bảo mật. Mình có thể hỗ trợ bạn về việc làm và nghề nghiệp.",List.of(),List.of(),Filters.empty());
            if(JobiText.obviousOffTopic(question))return finish(user,turn,"Mình chỉ hỗ trợ các câu hỏi về việc làm, tuyển dụng, công ty, CV, kỹ năng, phỏng vấn và nghề nghiệp. Bạn muốn tìm hiểu công việc nào?",List.of(),List.of(),Filters.empty());
            var contextual=JobiPerformance.measure("context_route",()->planner.local(question));
            var local=contextual.isPresent()?Optional.<JobiIntentService.Decision>empty():JobiPerformance.measure("route",()->intents.local(question));
            var fast=contextual.isPresent()||local.isPresent()||fastRouter==null?null:JobiPerformance.measure("route",()->fastRouter.route(question).orElse(null));
            Optional<JobiConversationContextService.State> previousContext=Optional.empty();
            List<Map<String,String>> recent;JobiIntentService.Decision decision;
            if(contextual.isPresent()){
                previousContext=JobiPerformance.measure("context",()->contexts.load(candidate,conversation));recent=List.of();decision=contextual.get();
                JobiPerformance.record("context_direct",0);
            }else if(local.isPresent()){
                decision=local.get();recent=decision.effectiveIntent().isAdvice()?conversations.recent(candidate,conversation):List.of();
                JobiPerformance.record("fast_intent",0);
            }else if(fast!=null){
                decision=intents.fast(fast.intent());
                recent=decision.effectiveIntent().isAdvice()&&!decision.needsData()?conversations.recent(candidate,conversation):List.of();
                JobiPerformance.record("fast_intent",0);
            }else{
                recent=JobiPerformance.measure("recent",()->conversations.recent(candidate,conversation));
                previousContext=JobiPerformance.measure("context",()->contexts.load(candidate,conversation));
                Filters prior=previousContext.map(JobiConversationContextService.State::filters).orElse(Filters.empty());
                decision=JobiPerformance.measure("classify",()->intents.classify(turn,question,recent,prior));
            }
            JobiIntent kind=decision.effectiveIntent();
            if(decision.action()==JobiIntentService.Action.CLARIFY)
                return finishClarification(user,turn,"Bạn đang muốn hỏi thêm về nội dung nào hoặc tin tuyển dụng nào? Hãy cho mình tên vị trí và điều bạn muốn tìm hiểu để mình trả lời đúng ngữ cảnh.",previousContext);
            if(kind==JobiIntent.OUT_OF_SCOPE)return finishText(user,turn,"Mình chỉ hỗ trợ các câu hỏi về việc làm, tuyển dụng, công ty, CV, kỹ năng, phỏng vấn và nghề nghiệp. Bạn có muốn tìm một vị trí phù hợp không?",kind,List.of());
            if(kind==JobiIntent.GENERAL_CHAT)return finishText(user,turn,"Chào bạn! Mình là Jobi, trợ lý tuyển dụng AI của JobConnect. Mình có thể giúp tìm việc thật, giải thích thông tin công ty, tư vấn lộ trình học, CV và chuẩn bị phỏng vấn. Bạn muốn bắt đầu từ đâu?",kind,List.of());
            if(kind==JobiIntent.PLATFORM_HELP)return finishText(user,turn,intents.platformHelp(question),kind,List.of());
            if(kind.isAdvice()&&!decision.needsData()){
                Advice advice=JobiPerformance.measure("advice",()->provider.chat(turn.id(),JobiPrompts.advice(kind),Map.of("question",question,"history",recent),Advice.class,turn.deadline()));
                if(advice==null)throw new DomainException(502,"Jobi chưa tạo được nội dung tư vấn đủ an toàn.");
                String text=JobiText.clean(advice.text());
                if(text.isBlank()||text.length()>2500||JobiText.injection(advice.text())||JobiText.ungroundedAdvice(text))throw new DomainException(502,"Jobi chưa tạo được nội dung tư vấn đủ an toàn.");
                return finishText(user,turn,"Đây là tư vấn chung, không phải thông tin của một tin tuyển dụng cụ thể.\n\n"+text,kind,advice.suggestedQuestions());
            }
            if(!decision.needsData())throw new DomainException(502,"Jobi chưa xác định được cách xử lý câu hỏi an toàn.");
            Intent intent=decision.criteria();
            var queryPlan=planner.plan(question,fast==null?request.filters():JobiFastIntentRouter.merge(request.filters(),fast.filters()),decision,previousContext,fast!=null&&fast.publicQuery());
            if(queryPlan.clarification()!=null)return finishClarification(user,turn,queryPlan.clarification(),previousContext);
            Filters filters=queryPlan.state().filters();
            if("COMPANY_QA".equals(intent.intent())&&filters.companyId()!=null){
                Company company=knowledge.company(filters.companyId()).orElseThrow(()->new DomainException(404,"Chưa tìm thấy công ty."));
                List<AnswerBlock> blocks=List.of("name","description","industry","size","address","website").stream().map(f->new AnswerBlock("COMPANY_FIELD",company.id(),f,f,null)).toList();
                return finishPlanned(user,turn,"Đây là thông tin công khai hiện có của công ty trên JobConnect. Mục chưa có dữ liệu sẽ được ghi rõ.",blocks,List.of(),queryPlan);
            }
            ProfileContext profile=request.useProfile()?knowledge.profile(candidate):new ProfileContext(List.of(),null);
            if(request.useProfile())conversations.profileUsed(turn.id(),candidate);
            String query=queryPlan.state().query();
            if(request.useProfile())query+=" Kỹ năng ứng viên: "+String.join(", ",profile.skills())+". Địa điểm tham khảo: "+JobiText.clean(profile.location());
            List<UUID> explicit=request.compareJobIds()==null||request.compareJobIds().isEmpty()?queryPlan.ids():request.compareJobIds();
            final var requestedIds=explicit;final String retrievalQuery=query;
            boolean publicQuery=fast!=null&&fast.publicQuery()&&!request.useProfile();
            var retrieval=JobiPerformance.measure("retrieve",()->queryPlan.state().salaryAbove()!=null&&requestedIds.isEmpty()
                    ?rag.retrieveRelative(turn,retrievalQuery,queryPlan.state().keywords(),filters,queryPlan.state().salaryAbove())
                    :publicQuery?rag.retrievePublic(turn,retrievalQuery,queryPlan.state().keywords(),filters,requestedIds)
                    :rag.retrieve(turn,retrievalQuery,queryPlan.state().keywords(),filters,requestedIds));
            if(retrieval.jobs().isEmpty()){
                var notices=retrieval.warnings().stream().map(warning->new AnswerBlock("NOTICE",null,null,"Thông tin tìm kiếm",warning)).toList();
                return finishPlanned(user,turn,JobiFallbackService.message(retrieval.status()),searchBlocks(notices,retrieval,queryPlan.state().keywords(),List.of()),List.of(),queryPlan);
            }
            GroundedPlan plan;var warnings=new ArrayList<>(retrieval.warnings());
            if(fast!=null||queryPlan.direct()||retrieval.status()==SearchStatus.NEAR||("COMPARE".equals(intent.intent())&&requestedIds!=null&&!requestedIds.isEmpty())){
                plan=new GroundedPlan(retrieval.jobs().stream().limit("COMPARE".equals(intent.intent())?3:20).map(JobSnapshot::id).toList(),!queryPlan.fields().isEmpty()?queryPlan.fields():"COMPARE".equals(intent.intent())?JobiFastIntentRouter.comparisonFields(question):List.of("title","requirements"));
                JobiPerformance.record("grounded_direct",0);
            }else{
              List<Map<String,Object>> context=new ArrayList<>();for(var job:retrieval.jobs()){
                Map<String,Object> source=new LinkedHashMap<>();source.put("jobId",job.id());source.put("title",JobiText.clean(job.title()));source.put("company",JobiText.clean(job.company().name()));
                source.put("requirements",JobiText.limitBytes(JobiText.clean(job.requirements()),1000));source.put("description",JobiText.limitBytes(JobiText.clean(job.description()),1000));context.add(source);
                source.put("salaryMin",job.salaryMin());source.put("salaryMax",job.salaryMax());source.put("currency",job.currency());source.put("location",job.location());source.put("benefits",JobiText.limitBytes(JobiText.clean(job.benefits()),500));
            }
            try{plan=JobiPerformance.measure("render",()->provider.chat(turn.id(),JobiPrompts.GROUND,Map.of("question",question,"jobs",context,"topK",retrieval.jobs().size(),"intent",intent.intent()),GroundedPlan.class,turn.deadline()));}
            catch(DomainException unavailable){
                if(unavailable.getStatus()!=503&&unavailable.getStatus()!=429)throw unavailable;
                plan=new GroundedPlan(retrieval.jobs().stream().limit("COMPARE".equals(intent.intent())?3:20).map(JobSnapshot::id).toList(),"COMPARE".equals(intent.intent())?List.of("title","salary","requirements","location"):List.of("title","requirements"));
                warnings.add("Gemini tạm thời chưa chọn được cách trình bày; các thông tin dưới đây được dựng trực tiếp từ dữ liệu JobConnect đã xác minh.");
            }
            }
            if(plan.jobIds()==null||plan.jobIds().size()>retrieval.jobs().size()||new HashSet<>(plan.jobIds()).size()!=plan.jobIds().size())throw new DomainException(502,"Danh sách nguồn AI không hợp lệ.");
            Set<UUID> allowed=retrieval.jobs().stream().map(JobSnapshot::id).collect(Collectors.toSet());if(!allowed.containsAll(plan.jobIds()))throw new DomainException(502,"AI trả về nguồn không tồn tại trong kết quả đã xác minh.");
            if(plan.jobIds().isEmpty()){
                var emptySelection=new SearchResult(List.of(),retrieval.semanticUsed(),warnings,SearchStatus.INCOMPLETE,retrieval.suggestedQuestions());
                var notices=warnings.stream().map(w->new AnswerBlock("NOTICE",null,null,"Thông tin xử lý",w)).toList();
                return finishPlanned(user,turn,"Tìm kiếm có trả về nguồn, nhưng Jobi chưa xác minh đủ độ liên quan để đề xuất tin cho câu hỏi này. Đây không phải kết luận database không có việc phù hợp; bạn có thể mô tả rõ hơn tiêu chí cần tìm.",searchBlocks(notices,emptySelection,queryPlan.state().keywords(),List.of()),List.of(),queryPlan);
            }
            var selectedIds=plan.jobIds();var selected=retrieval.jobs().stream().filter(j->selectedIds.contains(j.id())).limit("COMPARE".equals(intent.intent())?3:20).toList();
            var fresh=JobiPerformance.measure("verify",()->rag.revalidate(selected));
            if(fresh.isEmpty())return finishPlanned(user,turn,"Các tin tham chiếu đã thay đổi hoặc không còn phù hợp. Bạn hãy thử tìm lại để nhận dữ liệu mới nhất.",searchBlocks(warnings.stream().map(w->new AnswerBlock("NOTICE",null,null,"Thông tin xử lý",w)).toList(),new SearchResult(List.of(),retrieval.semanticUsed(),warnings,SearchStatus.INCOMPLETE,retrieval.suggestedQuestions()),queryPlan.state().keywords(),List.of()),List.of(),queryPlan);
            var blocks=new ArrayList<>(answers.blocks(fresh,plan.fields()));
            for(String warning:warnings)blocks.add(new AnswerBlock("NOTICE",null,null,"Thông tin xử lý",warning));
            if("SKILL_ADVICE".equals(intent.intent()))blocks.add(new AnswerBlock("SKILL_SUMMARY",null,null,"Nhu cầu kỹ năng trong mẫu",null));
            String summary="COMPARE".equals(intent.intent())?"Mình đặt các thông tin được công bố cạnh nhau để bạn dễ so sánh nhé.":JobiFallbackService.introduction(retrieval.status(),fresh.size(),queryPlan.state());
            if(queryPlan.detail())summary="Đây là thông tin đã xác minh của tin bạn đang hỏi trong danh sách trước.";
            if("COMPARE".equals(intent.intent())&&queryPlan.state().ids().size()>3)summary="Mình so sánh ba tin đầu trong danh sách trước; mỗi lần hỗ trợ tối đa ba tin.";
            if(queryPlan.state().salaryAbove()!=null&&requestedIds.isEmpty())summary+=" Chỉ hiển thị tin có cận trên lương công bố cao hơn mốc đã xác định; đây không phải mức lương tối thiểu được bảo đảm.";
            return finishPlanned(user,turn,summary,searchBlocks(blocks,retrieval,queryPlan.state().keywords(),fresh),answers.evidence(fresh),queryPlan);
        }catch(DomainException e){conversations.fail(turn.id(),"HTTP_"+e.getStatus());throw e;}
        catch(RuntimeException e){String code="PROCESSING_FAILED";for(Throwable cause=e;cause!=null;cause=cause.getCause())if(cause instanceof java.sql.SQLException database){code="DATABASE_"+database.getSQLState();break;}org.slf4j.LoggerFactory.getLogger(JobiChatService.class).warn("Jobi processing failure: {}",code);conversations.fail(turn.id(),code);throw new DomainException(503,"Jobi tạm thời chưa thể xử lý câu hỏi. Vui lòng thử lại sau.");}
    }
    private List<AnswerBlock> searchBlocks(List<AnswerBlock> blocks,SearchResult result,List<String> terms,List<JobSnapshot> jobs){
        var output=new ArrayList<>(blocks);output.add(new AnswerBlock("SEARCH_STATE",null,result.status().name(),null,null));
        result.suggestedQuestions().stream().limit(3).forEach(q->output.add(new AnswerBlock("SUGGESTION",null,null,null,q)));
        String requested=String.join("\n",JobiSearchRanker.terms(terms));
        if(!requested.isBlank())for(var job:jobs)output.add(new AnswerBlock("SEARCH_TERMS",job.id(),"v1",null,requested));
        return output;
    }
    private Turn finishPlanned(AuthenticatedUser user,StartedTurn turn,String text,List<AnswerBlock> blocks,List<Evidence> sources,JobiQueryPlanner.Plan plan){
        var state=contexts.results(plan.state(),sources,plan.detail(),plan.detail()?plan.ids().get(0):null);
        var storedBlocks=new ArrayList<>(blocks);storedBlocks.add(contexts.block(state));
        return finish(user,turn,text,storedBlocks,sources,state.filters());
    }
    private Turn finishClarification(AuthenticatedUser user,StartedTurn turn,String text,Optional<JobiConversationContextService.State> context){
        var blocks=new ArrayList<AnswerBlock>();blocks.add(new AnswerBlock("RESPONSE_KIND",null,"FOLLOW_UP",null,null));
        context.ifPresent(state->blocks.add(contexts.block(state)));
        return finish(user,turn,text,blocks,List.of(),context.map(JobiConversationContextService.State::filters).orElse(Filters.empty()));
    }
    private Turn finishText(AuthenticatedUser user,StartedTurn turn,String text,JobiIntent kind,List<String> suggestions){
        var blocks=new ArrayList<AnswerBlock>();
        blocks.add(new AnswerBlock("RESPONSE_KIND",null,kind.name(),null,null));
        if(suggestions!=null)suggestions.stream().filter(Objects::nonNull).map(JobiText::clean)
                .filter(s->!s.isBlank()&&s.length()<=180&&!JobiText.injection(s)&&!JobiText.ungroundedAdvice(s))
                .distinct().limit(3).forEach(s->blocks.add(new AnswerBlock("SUGGESTION",null,null,null,s)));
        return finish(user,turn,text,blocks,List.of(),Filters.empty());
    }
    private Turn finish(AuthenticatedUser user,StartedTurn turn,String text,List<AnswerBlock> blocks,List<Evidence> sources,Filters filters){
        var stored=JobiPerformance.measure("persist",()->conversations.completeAndRead(user,turn,text,blocks,sources,filters));
        return JobiPerformance.measure("hydrate",()->response(stored,turn.candidateId()));
    }
    @Scheduled(fixedDelayString="${jobconnect.ai.retention-delay-ms:3600000}",initialDelayString="${jobconnect.ai.retention-initial-ms:600000}")
    public void retention(){conversations.retention();}
}
