package com.jobconnect.ai;

import com.jobconnect.ai.JobiDtos.*;
import com.jobconnect.ai.JobiConversationRepository.StoredMessage;
import com.jobconnect.common.service.DomainException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import java.time.Clock;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
@ConditionalOnProperty(prefix="jobconnect.ai",name="enabled",havingValue="true")
public class JobiAnswerAssembler {
    private static final com.fasterxml.jackson.databind.ObjectMapper CONTEXT_JSON=new com.fasterxml.jackson.databind.ObjectMapper();
    public static final Set<String> FIELDS=Set.of("title","requirements","benefits","description","location","salary","employmentType","workplaceType");
    private final JobiKnowledgeRepository knowledge;private final JobiDocumentBuilder documents;private final Clock clock;
    public JobiAnswerAssembler(JobiKnowledgeRepository knowledge,JobiDocumentBuilder documents,Clock clock){this.knowledge=knowledge;this.documents=documents;this.clock=clock;}
    public List<AnswerBlock> blocks(List<JobSnapshot> jobs,List<String> fields){
        var selected=fields==null||fields.isEmpty()?List.of("title"):fields;
        if(selected.size()>8||!FIELDS.containsAll(selected))throw new DomainException(502,"AI yêu cầu trường thông tin không được phép.");
        List<AnswerBlock> result=new ArrayList<>();for(var job:jobs)for(String field:selected)result.add(new AnswerBlock("JOB_FIELD",job.id(),field,field,null));return result;
    }
    public List<Evidence> evidence(List<JobSnapshot> jobs){return jobs.stream().map(j->new Evidence(j.id(),documents.fingerprint(j),"job")).toList();}
    public Message hydrate(StoredMessage stored,ProfileContext profile){
        return hydrateAll(List.of(stored),profile).get(0);
    }
    public List<Message> hydrateAll(List<StoredMessage> messages,ProfileContext profile){
        Set<UUID> ids=messages.stream().filter(m->"ASSISTANT".equals(m.role())).flatMap(m->m.sources().stream()).map(Evidence::jobId).collect(Collectors.toSet());
        Map<UUID,JobSnapshot> snapshots=knowledge.load(ids).stream().collect(Collectors.toMap(JobSnapshot::id,Function.identity()));
        Set<UUID> companyIds=messages.stream().flatMap(m->m.blocks().stream()).filter(b->"COMPANY_FIELD".equals(b.type())).map(AnswerBlock::resourceId).collect(Collectors.toSet());
        Map<UUID,Company> companies=companyIds.isEmpty()?Map.of():knowledge.companies(companyIds);
        Set<UUID> skills=new HashSet<>(),categories=new HashSet<>();
        for(var message:messages)JobiConversationContextService.readState(message,CONTEXT_JSON).ifPresent(state->{
            if(state.filters().skillIds()!=null)skills.addAll(state.filters().skillIds());
            if(state.filters().categoryId()!=null)categories.add(state.filters().categoryId());
        });
        var names=skills.isEmpty()&&categories.isEmpty()?List.<JobiKnowledgeRepository.CatalogTerm>of():knowledge.criterionNames(skills,categories);
        return messages.stream().map(m->hydrate(m,profile,snapshots,companies,names)).toList();
    }
    private Message hydrate(StoredMessage stored,ProfileContext profile,Map<UUID,JobSnapshot> snapshots,Map<UUID,Company> companies,List<JobiKnowledgeRepository.CatalogTerm> names){
        if("USER".equals(stored.role()))return new Message(stored.id(),stored.role(),stored.content(),List.of(),List.of(),List.of(),List.of(),stored.createdAt(),clock.instant());
        var fingerprints=stored.sources().stream().collect(Collectors.toMap(Evidence::jobId,Evidence::fingerprint,(a,b)->a));
        var jobs=snapshots.values().stream().filter(j->fingerprints.containsKey(j.id())&&j.isPublic(clock.instant()))
                .filter(j->documents.fingerprint(j).equals(fingerprints.get(j.id()))).collect(Collectors.toMap(JobSnapshot::id,Function.identity()));
        var rendered=new ArrayList<AnswerBlock>();var ordered=new LinkedHashSet<UUID>();
        for(var block:stored.blocks()){
            if("JOB_FIELD".equals(block.type())){
                var job=jobs.get(block.resourceId());if(job!=null&&FIELDS.contains(block.field())){rendered.add(new AnswerBlock(block.type(),job.id(),block.field(),block.label(),field(job,block.field())));ordered.add(job.id());}
            }else if("COMPANY_FIELD".equals(block.type())){
                Optional.ofNullable(companies.get(block.resourceId())).ifPresent(c->{String text=switch(block.field()){case "description"->c.description();case "industry"->c.industry();case "address"->c.address();case "size"->c.size();case "website"->c.website();default->c.name();};rendered.add(new AnswerBlock("COMPANY_FIELD",c.id(),block.field(),block.label(),display(text)));});
            }else if("SKILL_SUMMARY".equals(block.type())&&!jobs.isEmpty()){
                Map<String,Long> counts=new TreeMap<>();for(var job:jobs.values())job.skills().stream().map(Skill::name).distinct().forEach(s->counts.merge(s,1L,Long::sum));
                Set<String> owned=profile.skills().stream().map(JobiText::fold).collect(Collectors.toSet());
                String text=counts.entrySet().stream().filter(e->!owned.contains(JobiText.fold(e.getKey()))).sorted(Map.Entry.<String,Long>comparingByValue().reversed()).limit(8).map(e->e.getKey()+" ("+e.getValue()+"/"+jobs.size()+" tin trong mẫu)").collect(Collectors.joining("; "));
                rendered.add(new AnswerBlock("SKILL_SUMMARY",null,null,"Kỹ năng tham khảo từ tin còn tuyển",text.isBlank()?"Bạn đã khai báo các kỹ năng trong mẫu tin này; hãy đọc yêu cầu chi tiết để tự đánh giá mức độ phù hợp.":text));
            }else if("SEARCH_TERMS".equals(block.type())&&"v1".equals(block.field())&&block.text()!=null){
                var job=jobs.get(block.resourceId());
                if(job!=null){
                    var terms=block.text().lines().map(JobiText::clean).filter(s->!s.isBlank()&&s.length()<=200).distinct().limit(8).toList();
                    var missing=terms.stream().filter(term->!JobiSearchRanker.contains(job.title(),term)&&!JobiSearchRanker.contains(job.requirements(),term)
                            &&!JobiSearchRanker.contains(job.description(),term)&&job.skills().stream().noneMatch(s->JobiSearchRanker.contains(s.name(),term))).toList();
                    if(!missing.isEmpty())rendered.add(new AnswerBlock("NOTICE",job.id(),null,"Mức độ khớp tham khảo",
                            JobiText.clean(job.title())+": chưa thấy bằng chứng khớp các từ khóa tham khảo “"+String.join(", ",missing)+"” trong dữ liệu công khai đã kiểm tra. Không xem đây là khớp đầy đủ."));
                }
            }else if("NOTICE".equals(block.type())){rendered.add(block);
            }
        }
        if(ordered.isEmpty()&&!jobs.isEmpty())ordered.addAll(jobs.keySet().stream().sorted().toList());
        List<JobCard> cards=ordered.stream().map(jobs::get).filter(Objects::nonNull).map(j->card(j,profile)).toList();
        String content=stored.content();if(!fingerprints.isEmpty()&&jobs.size()!=fingerprints.size())content="Một số tin tham chiếu đã thay đổi hoặc không còn công khai. Mình chỉ hiển thị lại các tin vẫn được xác minh.";
        return new Message(stored.id(),"ASSISTANT",content,rendered,cards,stored.sources().stream().filter(e->jobs.containsKey(e.jobId())).toList(),suggestions(stored,cards),stored.createdAt(),clock.instant(),
                JobiPresentation.of(stored,cards,!fingerprints.isEmpty()&&jobs.size()!=fingerprints.size(),names));
    }
    private List<String> suggestions(StoredMessage stored,List<JobCard> cards){
        String kind=stored.blocks().stream().filter(b->"RESPONSE_KIND".equals(b.type())).map(AnswerBlock::field).filter(Objects::nonNull).findFirst().orElse("");
        if("OUT_OF_SCOPE".equals(kind))return List.of();
        var suggested=stored.blocks().stream().filter(b->"SUGGESTION".equals(b.type())).map(AnswerBlock::text).filter(Objects::nonNull)
                .map(JobiText::clean).filter(s->!s.isBlank()&&s.length()<=180&&!JobiText.injection(s)&&!JobiText.ungroundedAdvice(s)).distinct().limit(3).toList();
        if(!suggested.isEmpty())return suggested;
        return switch(kind){
            case "CV_ADVICE"->List.of("Hướng dẫn tôi trình bày dự án trong CV", "Cách viết CV khi chưa có kinh nghiệm?");
            case "INTERVIEW_PREPARATION"->List.of("Cho tôi một số câu hỏi phỏng vấn Java", "Cách giới thiệu bản thân khi phỏng vấn?");
            case "SALARY_ADVICE"->List.of("Cách thương lượng lương khi chưa có kinh nghiệm?", "Tôi nên chuẩn bị gì trước khi đàm phán lương?");
            case "CAREER_ADVICE"->List.of("Java Backend Fresher cần học những gì?", "Hướng dẫn tôi viết CV Java Backend");
            case "PLATFORM_HELP"->List.of("Cách ứng tuyển trên JobConnect?", "Cách tải lên CV trên JobConnect?");
            default->cards.size()>=2?List.of("Tìm thêm việc phù hợp","So sánh các vị trí này")
                    :cards.size()==1?List.of("Tìm thêm việc phù hợp","Hướng dẫn tôi chuẩn bị phỏng vấn")
                    :List.of("Tìm việc Java", "Java Backend Fresher cần học những gì?", "Hướng dẫn tôi viết CV");
        };
    }
    public JobCard card(JobSnapshot j,ProfileContext profile){
        Set<String> owned=profile.skills().stream().map(JobiText::fold).collect(Collectors.toSet());
        var names=j.skills().stream().map(Skill::name).toList();String logo=j.company().logoUrl();if(logo!=null&&!logo.matches("(?i)^https?://.*"))logo=null;
        return new JobCard(j.id(),j.title(),j.company().id(),j.company().name(),logo,j.categoryName(),j.location(),j.employmentType(),j.workplaceType(),j.salaryMin(),j.salaryMax(),j.currency(),j.expiresAt(),names.stream().filter(s->owned.contains(JobiText.fold(s))).toList(),profile.skills().isEmpty()?List.of():names.stream().filter(s->!owned.contains(JobiText.fold(s))).toList(),"/jobs/"+j.id(),"/companies/"+j.company().id());
    }
    private String field(JobSnapshot job,String field){return switch(field){case "title"->job.title();case "requirements"->display(job.requirements());case "benefits"->display(job.benefits());case "description"->display(job.description());case "location"->display(job.location());case "employmentType"->display(job.employmentType());case "workplaceType"->display(job.workplaceType());case "salary"->job.salaryMin()==null&&job.salaryMax()==null?"Chưa công bố mức lương":(job.salaryMin()==null?"chưa nêu cận dưới":job.salaryMin().toPlainString())+" – "+(job.salaryMax()==null?"chưa nêu cận trên":job.salaryMax().toPlainString())+" "+(job.currency()==null?"chưa nêu tiền tệ":job.currency());default->throw new DomainException(502,"Trường thông tin không hợp lệ.");};}
    private String display(String text){return text==null||text.isBlank()?"Chưa cung cấp":JobiText.limitBytes(JobiText.clean(text),5000);}
}
