package com.jobconnect.ai;

import com.jobconnect.ai.JobiConversationContextService.State;
import com.jobconnect.ai.JobiDtos.*;
import com.jobconnect.ai.JobiIntentService.*;
import com.jobconnect.common.service.DomainException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Resolves only typed, allowlisted edits; neither Gemini nor the client can supply SQL or context IDs. */
@Service
@ConditionalOnProperty(prefix="jobconnect.ai", name="enabled", havingValue="true")
public class JobiQueryPlanner {
    public enum Mode { RESET, CONTINUE }
    public enum Field { QUERY, CATEGORY, COMPANY, LOCATION, EMPLOYMENT_TYPE, WORKPLACE_TYPE, SALARY, SKILLS, EXPERIENCE }
    public record Edit(Mode mode,List<Field> clearFields,Integer resultOrdinal,boolean higherSalary) { }
    public record Plan(State state,List<UUID> ids,List<String> fields,String clarification,boolean detail,boolean direct) {
        static Plan clarify(String text){return new Plan(null,List.of(),List.of(),text,false,false);}
    }
    private static final Map<String,Integer> ORDINALS=Map.ofEntries(Map.entry("nhat",1),Map.entry("mot",1),Map.entry("hai",2),
            Map.entry("ba",3),Map.entry("tu",4),Map.entry("bon",4),Map.entry("nam",5),Map.entry("sau",6),
            Map.entry("bay",7),Map.entry("tam",8),Map.entry("chin",9),Map.entry("muoi",10));
    private final JobiRagService rag;private final JobiKnowledgeRepository knowledge;private final JobiDocumentBuilder documents;private final Clock clock;
    public JobiQueryPlanner(JobiRagService rag,JobiKnowledgeRepository knowledge,JobiDocumentBuilder documents,Clock clock){
        this.rag=rag;this.knowledge=knowledge;this.documents=documents;this.clock=clock;
    }
    public Optional<Decision> local(String question){
        String text=JobiText.fold(question).replaceAll("[!?.]+$","").replaceAll("\\s+"," ").strip();
        if(JobiText.plainFollowUpComparison(question))return Optional.of(follow(Action.COMPARE,new Edit(Mode.CONTINUE,List.of(),null,false),null));
        if(!text.contains("so sanh")){
            var fieldFirst=Pattern.compile("^(?:cho toi biet |cho minh biet )?(?:yeu cau|ky nang|muc luong|luong|quyen loi|mo ta|dia diem|loai hinh|hinh thuc lam viec) (?:cua )?(?:cong viec|vi tri|tin|job) (?:thu|so) (nhat|mot|hai|ba|tu|bon|nam|sau|bay|tam|chin|muoi|[0-9]{1,2})(?: (?:la gi|gom nhung gi|nhu the nao))?$").matcher(text);
            if(fieldFirst.matches()){
                String value=fieldFirst.group(1);int number=value.matches("[0-9]+")?Integer.parseInt(value):ORDINALS.get(value);
                return Optional.of(follow(Action.JOB_DETAIL,new Edit(Mode.CONTINUE,List.of(),number,false),null));
            }
            var ordinal=Pattern.compile("^(?:cho toi biet |cho minh biet |vay )?(?:cong viec|vi tri|tin|job) (?:thu|so) (nhat|mot|hai|ba|tu|bon|nam|sau|bay|tam|chin|muoi|[0-9]{1,2})(?: (?:yeu cau|can|co|muc luong|luong|quyen loi|mo ta|dia diem|ky nang|lam|la).*)?$").matcher(text);
            if(ordinal.matches()){
                String value=ordinal.group(1);int number=value.matches("[0-9]+")?Integer.parseInt(value):ORDINALS.get(value);
                return Optional.of(follow(Action.JOB_DETAIL,new Edit(Mode.CONTINUE,List.of(),number,false),null));
            }
            if(text.matches("(?:cong viec|vi tri|tin|job) (?:nay|do) (?:yeu cau|can|co|luong|quyen loi|mo ta|dia diem|ky nang).+"))
                return Optional.of(follow(Action.JOB_DETAIL,new Edit(Mode.CONTINUE,List.of(),0,false),null));
        }
        if(text.matches("(?:co (?:cai|viec|job|cong viec) nao )?(?:luong cao hon|muc luong cao hon)(?: khong)?")
                ||text.matches("(?:tim|goi y) (?:viec|job|cong viec) luong cao hon(?: nua)?"))
            return Optional.of(follow(Action.SEARCH,new Edit(Mode.CONTINUE,List.of(),null,true),null));
        var location=Pattern.compile("^(?:chi (?:lay|tim)(?: (?:viec|cong viec))? (?:o|tai)|doi dia diem (?:sang|thanh)|con (?:o|tai)) (.{1,200}?)(?: thi sao)?$").matcher(text);
        if(location.matches())return Optional.of(follow(Action.SEARCH,new Edit(Mode.CONTINUE,List.of(),null,false),location.group(1)));
        for(var field:Field.values()){
            String label=switch(field){case LOCATION->"dia diem";case SALARY->"luong";case SKILLS->"ky nang";
                case EXPERIENCE->"kinh nghiem";case CATEGORY->"nganh nghe";case COMPANY->"cong ty";
                case EMPLOYMENT_TYPE->"loai hinh";case WORKPLACE_TYPE->"hinh thuc lam viec";case QUERY->"tu khoa";};
            if(text.matches("(?:bo (?:dieu kien |loc )?|khong (?:gioi han|loc|yeu cau) )"+label+"(?: nua)?"))
                return Optional.of(follow(Action.SEARCH,new Edit(Mode.CONTINUE,List.of(field),null,false),null));
        }
        return Optional.empty();
    }
    private Decision follow(Action action,Edit edit,String location){
        String type=action==Action.COMPARE?"COMPARE":action==Action.JOB_DETAIL?"JOB_DETAIL":"JOB_SEARCH";
        var criteria=new Intent(type,null,List.of(),location,null,null,List.of(),null,null,null,null,null,true);
        return new Decision(JobiIntent.FOLLOW_UP,action==Action.SEARCH?JobiIntent.JOB_SEARCH:JobiIntent.JOB_DETAIL,action,criteria,edit);
    }
    public Plan plan(String question,Filters explicit,Decision decision,Optional<State> context){
        return plan(question,explicit,decision,context,false);
    }
    public Plan plan(String question,Filters explicit,Decision decision,Optional<State> context,boolean canonicalCatalogSearch){
        Intent input=decision.criteria();Edit edit=decision.edit();
        boolean continuing=edit!=null?edit.mode()==Mode.CONTINUE:input.followUp();
        if(continuing&&context.isEmpty())return Plan.clarify("Mình chưa có ngữ cảnh tìm kiếm hoặc danh sách việc làm để tiếp nối. Bạn hãy tìm việc trước, hoặc nêu lại vị trí và điều kiện mong muốn.");
        State old=continuing?context.orElseThrow():new State(1,Filters.empty(),"",List.of(),List.of(),null,null);
        if(edit!=null&&edit.resultOrdinal()!=null)return detail(question,old,edit.resultOrdinal());
        if(decision.action()==Action.COMPARE&&continuing){
            String changed=changed(old);if(changed!=null)return Plan.clarify(changed);
            if(old.ids().size()<2)return Plan.clarify("Cần ít nhất hai tin đã được hiển thị để so sánh. Bạn hãy tìm thêm việc hoặc chọn hai đến ba tin cụ thể.");
            return new Plan(old,old.ids().stream().limit(3).toList(),JobiFastIntentRouter.comparisonFields(question),null,false,true);
        }
        Set<Field> clear=edit==null||edit.clearFields()==null?Set.of():new HashSet<>(edit.clearFields());
        Filters prior=clear(old.filters(),clear);
        Filters e=explicit==null?Filters.empty():explicit;
        UUID category=null,company=null;var skills=new ArrayList<UUID>();var positionWords=new ArrayList<String>();
        if(e.categoryId()==null&&present(input.categoryName())){
            category=knowledge.resolveName("categories",input.categoryName()).orElse(null);
            if(category==null)return Plan.clarify("Mình chưa xác định được ngành nghề bạn vừa nêu. Bạn hãy dùng tên ngành trên JobConnect hoặc nói rõ hơn.");
        }
        if(e.companyId()==null&&present(input.companyName())){
            company=knowledge.resolveName("companies",input.companyName()).orElse(null);
            if(company==null)return Plan.clarify("Mình chưa xác định được công ty bạn vừa nêu. Bạn hãy cho tên công ty đầy đủ để tránh giữ nhầm công ty của lần tìm trước.");
        }
        if((e.skillIds()==null||e.skillIds().isEmpty())&&input.skillNames()!=null)for(String name:input.skillNames()){
            var id=knowledge.resolveName("skills",name);
            if(id.isEmpty()){
                String position=JobiSearchTerms.positionKeyword(name);
                if(position==null)return Plan.clarify("Mình chưa xác định được kỹ năng “"+JobiText.clean(name)+"”. Bạn hãy nói rõ hơn; mình chưa bỏ điều kiện này để tìm rộng hơn.");
                positionWords.add(position);
            }else skills.add(id.get());
        }
        String location=present(e.location())?e.location():input.location();
        if(present(location)){
            String key=cityKey(location);
            var names=knowledge.catalogTerms().stream().filter(t->"location".equals(t.kind())&&cityKey(t.name()).equals(key))
                    .map(JobiKnowledgeRepository.CatalogTerm::name).distinct().toList();
            if(names.size()==1)location=names.get(0);
            // Preserve other explicitly supplied strings; no city is inferred from a different region.
        }
        var resolved=new Filters(null,category,company,location,input.employmentType(),input.workplaceType(),input.salaryMin(),input.salaryMax(),input.currency(),skills);
        var supplied=JobiFastIntentRouter.merge(e,resolved);
        if(present(e.location()))supplied=new Filters(supplied.q(),supplied.categoryId(),supplied.companyId(),location,supplied.employmentType(),supplied.workplaceType(),supplied.salaryMin(),supplied.salaryMax(),supplied.currency(),supplied.skillIds());
        String required=canonicalCatalogSearch?null:requiredTerms(input.keywords(),input.skillNames());
        for(String position:positionWords)required=join(required,position);
        String q=present(e.q())?e.q():join(prior.q(),required);
        if(!continuing)q=present(e.q())?e.q():required;
        if(q!=null&&q.length()>200)throw new DomainException(502,"Bộ từ khóa tiếp nối quá dài. Bạn hãy bắt đầu cuộc tìm kiếm mới với tiêu chí ngắn hơn.");
        supplied=new Filters(q,supplied.categoryId(),supplied.companyId(),supplied.location(),supplied.employmentType(),supplied.workplaceType(),supplied.salaryMin(),supplied.salaryMax(),supplied.currency(),supplied.skillIds());
        var stripped=new Intent(input.intent(),input.query(),input.keywords(),null,null,null,List.of(),null,null,null,null,null,continuing);
        Filters filters=rag.filters(supplied,stripped,prior);
        BigDecimal above=clear.contains(Field.SALARY)||e.salaryMin()!=null||e.salaryMax()!=null||present(e.currency())
                ||input.salaryMin()!=null||input.salaryMax()!=null||present(input.currency())?null:old.salaryAbove();
        if(!continuing&&filters.salaryMin()!=null&&JobiText.fold(question).matches(".*(?:muc luong|luong) (?:tren|lon hon|cao hon) [0-9].*")){
            if(!present(filters.currency()))return Plan.clarify("Bạn muốn tìm mức lương trên theo đơn vị tiền tệ nào?");
            above=filters.salaryMin();
        }
        if(edit!=null&&edit.higherSalary()){
            if(old.selectedJobId()!=null){
                String changed=changed(old);if(changed!=null)return Plan.clarify(changed);
                var selected=knowledge.load(old.selectedJobId()).orElse(null);
                if(selected==null||selected.salaryMax()==null||!present(selected.currency()))return Plan.clarify("Tin đã chọn chưa công bố đủ lương và tiền tệ để so sánh. Bạn muốn tìm từ mức nào và bằng đơn vị tiền nào?");
                above=selected.salaryMax();
                if(filters.currency()!=null&&!filters.currency().equalsIgnoreCase(selected.currency()))return Plan.clarify("Các mức lương khác đơn vị tiền tệ nên mình chưa so sánh trực tiếp. Bạn muốn dùng đơn vị nào?");
                filters=salary(filters,above,selected.currency());
            }else if(prior.salaryMin()!=null&&present(prior.currency())){
                above=old.salaryAbove()==null?prior.salaryMin():old.salaryAbove();filters=salary(filters,above,prior.currency());
            }else return Plan.clarify("Bạn muốn lương cao hơn mức nào, hay cao hơn tin thứ mấy trong danh sách? Hãy cho mình mốc lương và đơn vị tiền tệ để không đoán sai.");
        }
        if(above!=null&&filters.salaryMax()!=null&&above.compareTo(filters.salaryMax())>=0)
            return Plan.clarify("Mốc lương cao hơn đang vượt hoặc bằng giới hạn tối đa trước đó. Bạn muốn đổi giới hạn lương tối đa thành bao nhiêu?");
        String query=present(input.query())?input.query():old.query();
        List<String> keywords=present(filters.q())?JobiSearchTerms.words(filters.q()):input.keywords()==null||input.keywords().isEmpty()?old.keywords():input.keywords();
        if(!clear.isEmpty()){
            // Rebuild from the remaining trusted criteria; don't embed deleted terms from the old query.
            query=describe(filters);keywords=present(filters.q())?JobiSearchTerms.words(filters.q()):List.of();
        }else if(continuing)query=describe(filters)+(keywords.isEmpty()?"":". Kỹ năng tham khảo: "+String.join(", ",keywords));
        if(!present(query))query=describe(filters);
        var state=new State(1,filters,JobiText.limitBytes(JobiText.clean(query),1800),keywords.stream().limit(20).toList(),old.results(),old.selectedJobId(),above);
        return new Plan(state,List.of(),List.of(),null,false,edit!=null);
    }
    private Plan detail(String question,State state,int ordinal){
        if(ordinal==0&&JobiText.fold(question).matches(".*\\b(?:thu|so) 0+\\b.*"))return Plan.clarify("Số thứ tự tin bắt đầu từ 1. Bạn muốn hỏi tin thứ mấy trong danh sách?");
        if(ordinal<0||ordinal>20)return Plan.clarify("Mình chỉ tham chiếu được các tin trong danh sách đã hiển thị. Bạn muốn hỏi tin thứ mấy?");
        UUID selected=ordinal==0?state.selectedJobId():ordinal<=state.ids().size()?state.ids().get(ordinal-1):null;
        if(selected==null&&ordinal==0&&state.ids().size()==1)selected=state.ids().get(0);
        if(selected==null)return Plan.clarify("Danh sách trước chưa có tin ở vị trí đó hoặc có nhiều tin cần phân biệt. Bạn hãy chọn số thứ tự trong danh sách vừa hiển thị.");
        String changed=changed(state);if(changed!=null)return Plan.clarify(changed);
        var next=new State(1,state.filters(),state.query(),state.keywords(),state.results(),selected,state.salaryAbove());
        return new Plan(next,List.of(selected),JobiFastIntentRouter.comparisonFields(question),null,true,true);
    }
    private String changed(State state){
        Map<UUID,JobSnapshot> current=knowledge.load(state.ids()).stream().collect(Collectors.toMap(JobSnapshot::id,j->j));
        for(var reference:state.results()){
            var job=current.get(reference.jobId());
            if(job==null||!job.isPublic(clock.instant())||!documents.fingerprint(job).equals(reference.fingerprint()))
                return "Danh sách tham chiếu đã thay đổi, có tin không còn công khai hoặc đã hết hạn. Bạn hãy tìm lại để xác nhận thứ tự; mình không tự thay tin khác vào vị trí cũ.";
        }
        return null;
    }
    private Filters salary(Filters f,BigDecimal above,String currency){
        return new Filters(f.q(),f.categoryId(),f.companyId(),f.location(),f.employmentType(),f.workplaceType(),above,f.salaryMax(),currency,f.skillIds());
    }
    private Filters clear(Filters f,Set<Field> fields){
        String q=fields.contains(Field.QUERY)?null:f.q();
        if(fields.contains(Field.EXPERIENCE))q=JobiSearchTerms.withoutExperience(q);
        return new Filters(q,fields.contains(Field.CATEGORY)?null:f.categoryId(),fields.contains(Field.COMPANY)?null:f.companyId(),
                fields.contains(Field.LOCATION)?null:f.location(),fields.contains(Field.EMPLOYMENT_TYPE)?null:f.employmentType(),
                fields.contains(Field.WORKPLACE_TYPE)?null:f.workplaceType(),fields.contains(Field.SALARY)?null:f.salaryMin(),
                fields.contains(Field.SALARY)?null:f.salaryMax(),fields.contains(Field.SALARY)?null:f.currency(),fields.contains(Field.SKILLS)?List.of():f.skillIds());
    }
    private String requiredTerms(List<String> words,List<String> structuredSkills){
        if(words==null)return null;
        String result=words.stream().filter(Objects::nonNull).map(JobiText::clean).filter(this::present)
                .flatMap(w->Arrays.stream(w.split("\\s+"))).filter(word->structuredSkills==null||structuredSkills.stream().noneMatch(skill->
                        Pattern.compile("(?<![a-z0-9])"+Pattern.quote(JobiText.fold(word))+"(?![a-z0-9])").matcher(JobiText.fold(skill)).find()))
                .distinct().collect(Collectors.joining(" "));
        if(result.length()>200)throw new DomainException(502,"Bộ từ khóa được diễn giải quá dài. Bạn hãy rút gọn điều kiện tìm kiếm.");
        return result.isBlank()?null:result;
    }
    private String join(String a,String b){return !present(a)?b:!present(b)?a:Arrays.stream((a+" "+b).split("\\s+")).distinct().collect(Collectors.joining(" "));}
    private boolean present(String value){return value!=null&&!value.isBlank();}
    private String cityKey(String value){
        String key=JobiText.fold(value).replaceAll("[^a-z0-9]","");
        return Set.of("hcm","tphcm","hochiminh","thanhphohochiminh","saigon").contains(key)?"hcm":key;
    }
    private String describe(Filters f){
        return "Việc làm"+(present(f.q())?" "+f.q():"")+(present(f.location())?" tại "+f.location():"")
                +(f.salaryMin()!=null?" lương từ "+f.salaryMin()+" "+Objects.toString(f.currency(),""):"")
                +(present(f.employmentType())?" "+f.employmentType():"")+(present(f.workplaceType())?" "+f.workplaceType():"");
    }
}
