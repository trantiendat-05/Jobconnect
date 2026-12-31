package com.jobconnect.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobconnect.ai.JobiDtos.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import java.util.ArrayList;
import java.util.List;

@Component
@ConditionalOnProperty(prefix="jobconnect.ai",name="enabled",havingValue="true")
public class JobiDocumentBuilder {
    public static final String INDEX_VERSION="gemini-embedding-001:768:job-v1:l2";
    private final ObjectMapper json;
    public JobiDocumentBuilder(ObjectMapper json){this.json=json;}
    public String fingerprint(JobSnapshot job){try{return JobiText.hash(json.writeValueAsString(job));}catch(Exception e){throw new IllegalStateException("Cannot fingerprint public job");}}
    public IndexedDocument build(JobSnapshot job){
        String prefix=JobiText.limitBytes("Việc làm: "+JobiText.clean(job.title())+". Công ty: "+JobiText.clean(job.company().name())+".\n",400);
        String content="Ngành: "+job.categoryName()+"\nĐịa điểm: "+job.location()+"\nHình thức: "+job.employmentType()+" / "+job.workplaceType()
            +"\nLương: "+(job.salaryMin()==null?"chưa công bố":job.salaryMin())+" - "+(job.salaryMax()==null?"chưa công bố":job.salaryMax())+" "+(job.currency()==null?"":job.currency())
            +"\nMô tả: "+JobiText.clean(job.description())+"\nYêu cầu: "+JobiText.clean(job.requirements())+"\nQuyền lợi: "+JobiText.clean(job.benefits())
            +"\nCông ty: "+JobiText.clean(job.company().description())+"\nNgành công ty: "+JobiText.clean(job.company().industry())+"\nĐịa chỉ: "+JobiText.clean(job.company().address())
            +"\nDanh mục: "+JobiText.clean(job.categoryDescription())+"\nKỹ năng: "+job.skills().stream().map(s->JobiText.clean(s.name())+": "+JobiText.clean(s.description())).reduce((a,b)->a+"; "+b).orElse("");
        List<String> chunks=new ArrayList<>();String remaining=JobiText.clean(content);
        while(!remaining.isEmpty()){
            if(chunks.size()==12)throw new IllegalArgumentException("Public job exceeds the safe embedding chunk budget");
            String part=JobiText.limitBytes(remaining,1400);chunks.add(prefix+part);remaining=remaining.substring(part.length()).stripLeading();
        }
        return new IndexedDocument(job,fingerprint(job),List.copyOf(chunks));
    }
}
