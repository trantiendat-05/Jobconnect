package com.jobconnect.ai;

import com.jobconnect.ai.JobiDtos.*;
import com.jobconnect.common.service.DomainException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import java.time.Clock;
import java.time.Instant;
import java.util.*;

@Service
@ConditionalOnProperty(prefix="jobconnect.ai",name="enabled",havingValue="true")
public class JobiRagService {
    private JobiQueryEmbeddingCache queryCache;
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    public void setQueryCache(JobiQueryEmbeddingCache cache){this.queryCache=cache;}
    private final JobiKnowledgeRepository knowledge;private final JobiDocumentBuilder documents;private final JobiIndexRepository index;private final JobiProviderGateway provider;private final JobiAiProperties settings;private final Clock clock;private final JobiSearchRanker ranker;private final JobiFallbackService fallback;
    @org.springframework.beans.factory.annotation.Autowired
    public JobiRagService(JobiKnowledgeRepository knowledge,JobiDocumentBuilder documents,JobiIndexRepository index,JobiProviderGateway provider,JobiAiProperties settings,Clock clock,JobiSearchRanker ranker,JobiFallbackService fallback){this.knowledge=knowledge;this.documents=documents;this.index=index;this.provider=provider;this.settings=settings;this.clock=clock;this.ranker=ranker;this.fallback=fallback;}
    /** Explicit construction for isolated tests; production uses the injected components above. */
    public JobiRagService(JobiKnowledgeRepository knowledge,JobiDocumentBuilder documents,JobiIndexRepository index,JobiProviderGateway provider,JobiAiProperties settings,Clock clock){this(knowledge,documents,index,provider,settings,clock,new JobiSearchRanker(),new JobiFallbackService(knowledge));}
    public SearchResult retrieve(StartedTurn turn,String query,List<String> keywords,Filters filters,List<UUID> explicitIds){
        return retrieveInternal(turn,query,keywords,filters,explicitIds,false);
    }
    public SearchResult retrievePublic(StartedTurn turn,String canonicalPublicQuery,List<String> keywords,Filters filters,List<UUID> explicitIds){
        return retrieveInternal(turn,canonicalPublicQuery,keywords,filters,explicitIds,true);
    }
    private SearchResult retrieveInternal(StartedTurn turn,String query,List<String> keywords,Filters filters,List<UUID> explicitIds,boolean publicQuery){
        return retrieveInternal(turn,query,keywords,filters,explicitIds,publicQuery,null);
    }
    public SearchResult retrieveRelative(StartedTurn turn,String query,List<String> keywords,Filters filters,java.math.BigDecimal above){
        return retrieveInternal(turn,query,keywords,filters,null,false,above);
    }
    private SearchResult retrieveInternal(StartedTurn turn,String query,List<String> keywords,Filters filters,List<UUID> explicitIds,boolean publicQuery,java.math.BigDecimal above){
        if(explicitIds!=null&&!explicitIds.isEmpty()){
            var loaded=knowledge.load(explicitIds).stream().filter(j->j.isPublic(clock.instant())).collect(java.util.stream.Collectors.toMap(JobSnapshot::id,j->j));
            List<JobSnapshot> jobs=explicitIds.stream().map(loaded::get).filter(Objects::nonNull).toList();
            if(jobs.size()!=new HashSet<>(explicitIds).size())throw new DomainException(404,"Một tin được yêu cầu không còn công khai hoặc đã hết hạn.");
            return new SearchResult(jobs,false,List.of());
        }
        List<String> terms=JobiSearchRanker.terms(keywords);var warnings=new ArrayList<String>();
        List<UUID> lexical=List.of(),hard=null,semantic=List.of();boolean lexicalFailed=false,semanticUsed=false,incomplete=false;
        // SQL is cheap and decisive when no Job satisfies the mandatory predicates: don't spend an embedding call then.
        try{
            lexical=JobiPerformance.measure("lexical_sql",()->lexical(filters,terms,above));
            if(lexical.isEmpty()){
                hard=terms.isEmpty()?lexical:lexical(filters,List.of(),above);
                if(hard.isEmpty())return empty(filters,above,false,false,warnings);
            }
        }catch(org.springframework.dao.DataAccessException failure){lexicalFailed=true;incomplete=true;warnings.add("Nhánh tìm từ khóa/bộ lọc đang tạm thời không sẵn sàng.");}
        try{
            // Leave time to reload, verify and persist SQL results after a slow embedding request.
            Instant until=lexical.isEmpty()?turn.deadline():turn.deadline().minusSeconds(4);
            if(!until.isAfter(clock.instant()))throw new DomainException(504,"Hết thời gian tìm kiếm ngữ nghĩa.");
            java.util.function.Supplier<float[]> loader=()->provider.embed(turn.id(),false,List.of(JobiText.limitBytes(JobiText.clean(query),1000)),until).get(0);
            var vector=JobiPerformance.measure("embedding",()->publicQuery&&queryCache!=null?queryCache.get(query,until,loader):loader.get());
            semantic=above==null?knowledge.semantic(vector,filters,JobiDocumentBuilder.INDEX_VERSION,30,clock.instant()):knowledge.semantic(vector,filters,JobiDocumentBuilder.INDEX_VERSION,30,clock.instant(),above);semanticUsed=true;
        }catch(DomainException failure){
            if(failure.getStatus()==504&&(lexical.isEmpty()||!clock.instant().isBefore(turn.deadline())))throw failure;
            incomplete=true;warnings.add("Tạm dùng kết quả từ khóa/bộ lọc vì semantic search chưa sẵn sàng.");
        }
        catch(org.springframework.dao.DataAccessException|IllegalStateException failure){incomplete=true;warnings.add("Truy vấn ngữ nghĩa đang không sẵn sàng; không có kết quả vector chưa xác minh được sử dụng.");}
        if(lexicalFailed&&semantic.isEmpty())throw new DomainException(503,"Các nhánh tìm kiếm đang không sẵn sàng. Jobi chưa thể xác minh kết quả; đây không phải kết luận không có việc phù hợp.");
        Map<UUID,String> fingerprints=Map.of();
        if(!semantic.isEmpty())try{fingerprints=index.fingerprints(new HashSet<>(semantic));}
        catch(org.springframework.dao.DataAccessException failure){semantic=List.of();incomplete=true;warnings.add("Chưa kiểm chứng được phiên bản chỉ mục; chỉ dùng nguồn từ khóa/bộ lọc hiện tại.");}
        var ids=new LinkedHashSet<UUID>();ids.addAll(lexical);ids.addAll(semantic);
        var loaded=knowledge.load(ids);var snapshots=new HashMap<UUID,JobSnapshot>();loaded.forEach(j->snapshots.put(j.id(),j));
        var freshSemantic=new ArrayList<UUID>();
        for(UUID id:semantic){var job=snapshots.get(id);if(job!=null&&documents.fingerprint(job).equals(fingerprints.get(id)))freshSemantic.add(id);}
        if(freshSemantic.size()!=semantic.size()){incomplete=true;warnings.add("Một phần chỉ mục đã cũ hoặc nguồn đã thay đổi; các nguồn đó không được dùng làm bằng chứng ngữ nghĩa.");}
        Map<UUID,Double> score=new HashMap<>();for(var branch:List.of(freshSemantic,lexical))for(int i=0;i<branch.size();i++)score.merge(branch.get(i),1.0/(61+i),Double::sum);
        final Filters applied=filters;
        var valid=new ArrayList<>(loaded.stream().filter(j->score.containsKey(j.id()))
                .filter(j->ranker.matches(j,applied,above,clock.instant()))
                .filter(j->JobiSearchRanker.relevant(ranker.evidence(j,applied,terms))).toList());
        if(valid.size()<score.size())incomplete=true;
        boolean nearFallback=false;
        if(valid.isEmpty()&&!lexicalFailed&&(JobiSearchRanker.anchored(filters)||terms.isEmpty())){
            try{
                if(hard==null)hard=lexical(filters,List.of(),above);
                var missing=hard.stream().filter(id->!snapshots.containsKey(id)).toList();
                if(!missing.isEmpty())knowledge.load(missing).forEach(j->snapshots.put(j.id(),j));
                valid.addAll(hard.stream().map(snapshots::get).filter(Objects::nonNull).filter(j->ranker.matches(j,applied,above,clock.instant()))
                        .filter(j->JobiSearchRanker.relevant(ranker.evidence(j,applied,terms))).toList());
                nearFallback=!valid.isEmpty();
            }catch(org.springframework.dao.DataAccessException failure){incomplete=true;warnings.add("Chưa kiểm tra được các tin cùng bộ lọc bắt buộc; Jobi không tự nới điều kiện.");}
        }
        if(valid.isEmpty()){
            if(lexicalFailed)throw new DomainException(503,"Chưa có nhánh tìm kiếm đủ khả dụng để xác minh kết quả. Vui lòng thử lại sau.");
            if(semanticUsed)try{
                var coverage=knowledge.coverage(filters,JobiDocumentBuilder.INDEX_VERSION,above,clock.instant());
                if(coverage!=null&&coverage.indexed()<coverage.eligible()){incomplete=true;warnings.add("Chỉ mục ngữ nghĩa chưa bao phủ hết tập tin theo bộ lọc; kết quả rỗng chưa chứng minh không có cách diễn đạt tương đương.");}
            }catch(org.springframework.dao.DataAccessException failure){incomplete=true;warnings.add("Chưa xác định được độ phủ của chỉ mục tìm kiếm.");}
            return empty(filters,above,semanticUsed,incomplete,warnings);
        }
        valid.sort(ranker.order(filters,terms,score));var selected=valid.stream().limit(settings.getRetrievalTopK()).toList();
        boolean near=nearFallback||selected.stream().allMatch(j->ranker.evidence(j,applied,terms).near());
        if(nearFallback||selected.stream().anyMatch(j->ranker.evidence(j,applied,terms).matched()<terms.size()))
            warnings.add("Một số từ khóa tham khảo chưa khớp đủ; các tin vẫn phải đáp ứng bộ lọc bắt buộc. Không tự coi tương đồng ngữ nghĩa là khớp chính xác mọi yêu cầu.");
        if(selected.stream().anyMatch(j->!ranker.evidence(j,applied,terms).salaryVerified()))
            warnings.add("Có tin chưa công bố đủ khoảng lương hoặc chưa xác định đơn vị tiền tệ cho yêu cầu lương; các tin này không được xem là đã xác nhận khớp lương.");
        return new SearchResult(selected,semanticUsed,List.copyOf(new LinkedHashSet<>(warnings)),near?SearchStatus.NEAR:SearchStatus.MATCH,List.of());
    }
    private List<UUID> lexical(Filters filters,List<String> terms,java.math.BigDecimal above){
        return above==null?knowledge.lexical(filters,terms,30,clock.instant()):knowledge.lexical(filters,terms,30,clock.instant(),above);
    }
    private SearchResult empty(Filters filters,java.math.BigDecimal above,boolean semanticUsed,boolean incomplete,List<String> warnings){
        var advice=fallback.diagnose(filters,above,clock.instant());var all=new ArrayList<>(warnings);all.addAll(advice.warnings());
        return new SearchResult(List.of(),semanticUsed,List.copyOf(new LinkedHashSet<>(all)),incomplete?SearchStatus.INCOMPLETE:SearchStatus.NO_MATCH,advice.questions());
    }
    public List<JobSnapshot> revalidate(Collection<JobSnapshot> jobs){
        var previous=new HashMap<UUID,String>();for(var job:jobs)previous.put(job.id(),documents.fingerprint(job));
        Map<UUID,JobSnapshot> valid=new HashMap<>();knowledge.load(previous.keySet()).stream().filter(j->j.isPublic(clock.instant()))
                .filter(j->documents.fingerprint(j).equals(previous.get(j.id()))).forEach(j->valid.put(j.id(),j));
        return jobs.stream().map(j->valid.get(j.id())).filter(Objects::nonNull).toList();
    }
    public Filters filters(Filters explicit,Intent intent,Filters previous){
        Filters e=explicit==null?Filters.empty():explicit,p=intent.followUp()&&previous!=null?previous:Filters.empty();
        UUID category=e.categoryId()!=null?e.categoryId():knowledge.resolveName("categories",intent.categoryName()).orElse(p.categoryId());
        UUID company=e.companyId()!=null?e.companyId():knowledge.resolveName("companies",intent.companyName()).orElse(p.companyId());
        if(intent.companyName()!=null&&!intent.companyName().isBlank()&&company==null)throw new DomainException(404,"Chưa tìm thấy công ty có tên chính xác đó. Bạn có thể cung cấp tên đầy đủ hoặc chọn công ty trên website.");
        var skills=new ArrayList<UUID>();if(e.skillIds()!=null)skills.addAll(e.skillIds());
        if(skills.isEmpty()&&intent.skillNames()!=null)for(String name:intent.skillNames().stream().limit(20).toList())knowledge.resolveName("skills",name).ifPresent(skills::add);
        if(skills.isEmpty()&&p.skillIds()!=null)skills.addAll(p.skillIds());
        var min=e.salaryMin()!=null?e.salaryMin():(intent.salaryMin()!=null?intent.salaryMin():p.salaryMin());
        var max=e.salaryMax()!=null?e.salaryMax():(intent.salaryMax()!=null?intent.salaryMax():p.salaryMax());
        if(min!=null&&min.signum()<0||max!=null&&max.signum()<0||min!=null&&max!=null&&min.compareTo(max)>0)throw new DomainException(400,"Khoảng lương không hợp lệ.");
        var ceiling=new java.math.BigDecimal("999999999999.99");
        if(min!=null&&(min.compareTo(ceiling)>0||min.stripTrailingZeros().scale()>2)||max!=null&&(max.compareTo(ceiling)>0||max.stripTrailingZeros().scale()>2))throw new DomainException(400,"Mức lương vượt định dạng NUMERIC(14,2).");
        String employment=first(e.employmentType(),intent.employmentType(),p.employmentType());
        String query=JobiSearchTerms.requireExperience(first(e.q(),null,p.q()),JobiSearchTerms.experience(employment));
        return new Filters(query,category,company,first(e.location(),intent.location(),p.location()),JobiSearchTerms.employment(employment),JobiSearchTerms.workplace(first(e.workplaceType(),intent.workplaceType(),p.workplaceType())),min,max,first(e.currency(),intent.currency(),p.currency()),skills.stream().distinct().toList());
    }
    private String first(String a,String b,String c){return a!=null&&!a.isBlank()?a:b!=null&&!b.isBlank()?b:c;}
}
