package com.jobconnect.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobconnect.ai.JobiConversationRepository.StoredMessage;
import com.jobconnect.ai.JobiDtos.*;
import java.util.*;

/** Read-only, bounded projection. It neither searches nor calls a model or exposes private context JSON. */
final class JobiPresentation {
    private static final ObjectMapper JSON=new ObjectMapper();
    private static final Set<String> KINDS=Set.of("CV_ADVICE","INTERVIEW_PREPARATION","SALARY_ADVICE",
            "CAREER_ADVICE","PLATFORM_HELP","OUT_OF_SCOPE","GENERAL_CHAT");
    private JobiPresentation(){ }

    static Presentation of(StoredMessage message,List<JobCard> cards,boolean changed){
        return of(message,cards,changed,List.of());
    }
    static Presentation of(StoredMessage message,List<JobCard> cards,boolean changed,List<JobiKnowledgeRepository.CatalogTerm> names){
        var state=JobiConversationContextService.readState(message,JSON);
        String kind=message.blocks().stream().filter(b->"RESPONSE_KIND".equals(b.type()))
                .map(AnswerBlock::field).filter(Objects::nonNull).findFirst().orElse("");
        boolean clarification="FOLLOW_UP".equals(kind);
        SearchStatus status=null;
        for(var block:message.blocks())if("SEARCH_STATE".equals(block.type())){
            try{status=SearchStatus.valueOf(block.field());}catch(IllegalArgumentException|NullPointerException ignored){ }
            break;
        }
        if(state.isEmpty()&&status==null&&!clarification&&!KINDS.contains(kind))return null;
        String type=clarification?"CLARIFICATION":KINDS.contains(kind)?kind:
                message.blocks().stream().anyMatch(b->"COMPANY_FIELD".equals(b.type()))?"COMPANY_QA":
                state.isPresent()&&state.get().selectedJobId()!=null?"JOB_DETAIL":"SEARCH";
        if(changed)status=SearchStatus.INCOMPLETE;
        var criteria=new ArrayList<Criterion>();var positions=new ArrayList<JobPosition>();
        if(state.isPresent()){
            var s=state.get();var f=s.filters();
            String query=JobiSearchTerms.withoutExperience(f.q());
            add(criteria,"QUERY","Từ khóa",query,"Bỏ điều kiện từ khóa");
            boolean experience=f.q()!=null&&!Objects.equals(query,f.q());
            if(experience){
                String value=JobiText.fold(f.q()).contains("khong yeu cau kinh nghiem")?"Không yêu cầu kinh nghiệm":
                    Arrays.stream(f.q().split("\\s+")).map(JobiSearchTerms::experience).filter(Objects::nonNull).distinct().collect(java.util.stream.Collectors.joining(", "));
                add(criteria,"EXPERIENCE","Kinh nghiệm",value,"Bỏ điều kiện kinh nghiệm");
            }
            var skillNames=f.skillIds()==null?List.<String>of():names.stream().filter(n->"skill".equals(n.kind())&&f.skillIds().contains(n.id())).map(JobiKnowledgeRepository.CatalogTerm::name).distinct().toList();
            if((query==null||query.isBlank())&&!s.keywords().isEmpty()){
                var references=s.keywords().stream().filter(word->skillNames.stream().noneMatch(n->JobiSearchRanker.contains(n,word))).toList();
                add(criteria,"REFERENCE","Từ khóa",String.join(", ",references),null);
            }
            add(criteria,"LOCATION","Địa điểm",f.location(),"Không giới hạn địa điểm nữa");
            if(f.categoryId()!=null)add(criteria,"CATEGORY","Ngành nghề",names.stream().filter(n->"category".equals(n.kind())&&f.categoryId().equals(n.id())).map(JobiKnowledgeRepository.CatalogTerm::name).findFirst().orElse(null),"Bỏ điều kiện ngành nghề");
            if(f.companyId()!=null)add(criteria,"COMPANY","Công ty",cards.stream().filter(c->f.companyId().equals(c.companyId())).map(JobCard::companyName).findFirst().orElse("Đã chọn công ty"),"Bỏ điều kiện công ty");
            add(criteria,"EMPLOYMENT_TYPE","Loại hình",f.employmentType(),"Bỏ điều kiện loại hình");
            add(criteria,"WORKPLACE_TYPE","Hình thức",f.workplaceType(),"Bỏ điều kiện hình thức làm việc");
            if(s.salaryAbove()!=null)add(criteria,"SALARY","Mức lương","Trần lương công bố > "+money(s.salaryAbove())+" "+Objects.toString(f.currency(),"(chưa xác định tiền tệ)"),"Bỏ điều kiện lương");
            else if(f.salaryMin()!=null||f.salaryMax()!=null)add(criteria,"SALARY","Khoảng lương",
                    (f.salaryMin()==null?"Đến "+money(f.salaryMax()):f.salaryMax()==null?"Từ "+money(f.salaryMin()):money(f.salaryMin())+" – "+money(f.salaryMax()))+" "+Objects.toString(f.currency(),"(chưa xác định tiền tệ)"),"Bỏ điều kiện lương");
            add(criteria,"SKILLS","Kỹ năng",String.join(", ",skillNames),"Bỏ điều kiện kỹ năng");
            for(var card:cards){int index=s.ids().indexOf(card.jobId());if(index>=0)positions.add(new JobPosition(card.jobId(),index+1));}
        }
        return new Presentation(type,status,List.copyOf(criteria),List.copyOf(positions),clarification,changed);
    }
    private static String money(java.math.BigDecimal value){return java.text.NumberFormat.getNumberInstance(java.util.Locale.forLanguageTag("vi-VN")).format(value);}
    private static void add(List<Criterion> list,String key,String label,String value,String clear){
        if(value!=null&&!value.isBlank())list.add(new Criterion(key,label,JobiText.limitBytes(JobiText.clean(value),500),clear));
    }
}
