package com.jobconnect.ai;

import com.jobconnect.ai.JobiDtos.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;

/** Strict grammar + real public catalog. Ambiguous/complex requests still go to the LLM. */
@Component
@ConditionalOnProperty(prefix="jobconnect.ai",name="enabled",havingValue="true")
public class JobiFastIntentRouter {
    private static final Pattern SEARCH=Pattern.compile("^(?:hay |giup toi |toi muon |toi can )?(?:tim|goi y) (?:cong viec|viec lam|viec) (.+)$");
    private static final Pattern COMPANY=Pattern.compile(
            "^(?:(?:cho (?:mình|tôi)|xin) )?(?:thông tin|giới thiệu)(?: về)? (công ty .{1,240}?)[?.!]*$",
            Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
    public record Decision(Intent intent, Filters filters, boolean publicQuery) { }
    private final JobiKnowledgeRepository knowledge;private final Clock clock;
    private volatile List<JobiKnowledgeRepository.CatalogTerm> terms=List.of();
    private volatile Instant expires=Instant.MIN;
    public JobiFastIntentRouter(JobiKnowledgeRepository knowledge,Clock clock){this.knowledge=knowledge;this.clock=clock;}
    public void invalidate(){expires=Instant.MIN;}
    private List<JobiKnowledgeRepository.CatalogTerm> catalog(){
        if(!expires.isAfter(clock.instant()))synchronized(this){if(!expires.isAfter(clock.instant())){terms=List.copyOf(knowledge.catalogTerms());expires=clock.instant().plusSeconds(60);}}
        return terms;
    }
    public Optional<Decision> route(String question){
        var company=COMPANY.matcher(question.strip());
        if(company.matches()){
            var id=knowledge.uniqueCompany(company.group(1).strip());
            if(id.isPresent())return Optional.of(new Decision(intent("COMPANY_QA",question,List.of()),
                    new Filters(null,null,id.get(),null,null,null,null,null,null,List.of()),false));
        }
        String folded=JobiText.fold(question).replaceAll("\\s+"," ").replaceAll("[!.?]+$","").strip();
        if(folded.matches("(?:lam the nao de |cach |huong dan )?(?:viet|trinh bay|cai thien|chuan bi) (?:mot |ban )?(?:cv|ho so xin viec|phong van)(?: [a-z0-9 ,:-]{0,150})?")
                && !folded.matches(".*(cong ty|dang tuyen|muc luong|tim viec).*"))
            return Optional.of(new Decision(intent(folded.contains("phong van")?"INTERVIEW_PREPARATION":"CV_ADVICE",question,List.of()),Filters.empty(),false));
        if(folded.equals("nha tuyen dung dang can ky nang nao"))
            return Optional.of(new Decision(intent("SKILL_ADVICE","Kỹ năng trong việc làm đang tuyển",List.of()),Filters.empty(),true));
        var match=SEARCH.matcher(folded);if(!match.matches())return Optional.empty();
        String body=match.group(1).replaceAll(" dang tuyen$","").strip(),location=null;
        int at=body.lastIndexOf(" tai ");if(at>=0){String candidate=body.substring(at+5).strip();body=body.substring(0,at).strip();var found=catalog().stream().filter(t->t.kind().equals("location")&&JobiText.fold(t.name()).equals(candidate)).map(JobiKnowledgeRepository.CatalogTerm::name).distinct().toList();if(found.size()!=1)return Optional.empty();location=found.get(0);}
        final String name=body;
        var found=catalog().stream().filter(t->!t.kind().equals("location")&&JobiText.fold(t.name()).equals(name)).toList();
        // A unique whole-word catalog phrase supports e.g. Java -> Lập trình Java, without guessing JavaScript.
        if(found.isEmpty()&&name.length()>=3&&!Set.of("viec","lam","cong","nghe","nhan","toi","ban","anh","chi","can","nam","tin","trinh","thong").contains(name)){
            var alias=Pattern.compile("(?<![a-z0-9])"+Pattern.quote(name)+"(?![a-z0-9])");
            found=catalog().stream().filter(t->!t.kind().equals("location")&&alias.matcher(JobiText.fold(t.name())).find()).toList();
        }
        if(found.size()!=1)return Optional.empty();var term=found.get(0);
        String keyword=name;
        var original=Pattern.compile("(?iu)^(?:hãy |giúp tôi |tôi muốn |tôi cần )?(?:tìm|gợi ý) (?:công việc|việc làm|việc) (.+?)(?: tại .+)?$").matcher(question.strip().replaceAll("[!.?]+$",""));
        if(original.matches()){
            String value=original.group(1).replaceAll("(?iu) đang tuyển$","").strip();
            if(JobiText.fold(value).equals(name))keyword=value;
        }
        // Catalog recognition supplies search evidence, not an explicit mandatory skill filter.
        var filters=new Filters(null,term.kind().equals("category")?term.id():null,null,location,null,null,null,null,null,List.of());
        String query="Việc làm "+term.name()+(location==null?"":" tại "+location);
        return Optional.of(new Decision(intent("JOB_SEARCH",query,term.kind().equals("skill")?List.of(keyword):List.of()),filters,true));
    }
    private Intent intent(String type,String query,List<String> keywords){return new Intent(type,query,keywords,null,null,null,List.of(),null,null,null,null,null,false);}
    public static Filters merge(Filters explicit,Filters resolved){
        if(explicit==null)return resolved;
        return new Filters(explicit.q()!=null?explicit.q():resolved.q(),explicit.categoryId()!=null?explicit.categoryId():resolved.categoryId(),explicit.companyId()!=null?explicit.companyId():resolved.companyId(),explicit.location()!=null?explicit.location():resolved.location(),explicit.employmentType()!=null?explicit.employmentType():resolved.employmentType(),explicit.workplaceType()!=null?explicit.workplaceType():resolved.workplaceType(),explicit.salaryMin()!=null?explicit.salaryMin():resolved.salaryMin(),explicit.salaryMax()!=null?explicit.salaryMax():resolved.salaryMax(),explicit.currency()!=null?explicit.currency():resolved.currency(),explicit.skillIds()!=null&&!explicit.skillIds().isEmpty()?explicit.skillIds():resolved.skillIds());
    }
    public static List<String> comparisonFields(String question){
        String text=JobiText.fold(question);var fields=new ArrayList<String>();fields.add("title");
        if(text.contains("luong"))fields.add("salary");if(text.contains("yeu cau")||text.contains("ky nang"))fields.add("requirements");if(text.contains("quyen loi"))fields.add("benefits");if(text.contains("dia diem"))fields.add("location");
        if(text.contains("mo ta"))fields.add("description");if(text.contains("loai hinh"))fields.add("employmentType");if(text.contains("hinh thuc"))fields.add("workplaceType");
        return fields.size()==1?List.of("title","salary","requirements","location"):fields;
    }
}
