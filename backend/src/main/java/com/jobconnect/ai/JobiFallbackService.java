package com.jobconnect.ai;

import com.jobconnect.ai.JobiDtos.*;
import com.jobconnect.ai.JobiQueryPlanner.Field;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

/** Diagnostics may suggest an explicit edit, but never supply relaxed candidates as valid Job cards. */
@Service
@ConditionalOnProperty(prefix="jobconnect.ai",name="enabled",havingValue="true")
public class JobiFallbackService {
    public record Advice(List<String> questions,List<String> warnings) { }
    private final JobiKnowledgeRepository knowledge;
    public JobiFallbackService(JobiKnowledgeRepository knowledge){this.knowledge=knowledge;}
    public Advice diagnose(Filters f,BigDecimal above,Instant now){
        var choices=new LinkedHashMap<Field,Filters>();
        for(Field field:List.of(Field.LOCATION,Field.SALARY,Field.EXPERIENCE,Field.CATEGORY,Field.SKILLS,Field.WORKPLACE_TYPE,Field.EMPLOYMENT_TYPE,Field.COMPANY,Field.QUERY)){
            var candidate=without(f,field);
            if(!candidate.equals(f)){choices.put(field,candidate);if(choices.size()==4)break;}
        }
        if(choices.isEmpty())return new Advice(List.of("Tôi nên mô tả vị trí và kỹ năng mong muốn như thế nào?"),List.of());
        try{
            var possible=knowledge.relaxations(choices,above,now);
            var questions=possible.stream().filter(choices::containsKey).map(this::question).distinct().limit(3).toList();
            if(questions.isEmpty())return new Advice(List.of("Tôi nên mô tả vị trí và kỹ năng mong muốn như thế nào?"),List.of());
            return new Advice(questions,List.of("Ở lượt tìm kiếm này, có thể thử mở rộng từng điều kiện được gợi ý. Các điều kiện bắt buộc vẫn được giữ; chỉ thay đổi khi bạn chủ động chọn một gợi ý."));
        }catch(DataAccessException unavailable){
            return new Advice(List.of("Tôi nên mô tả vị trí và kỹ năng mong muốn như thế nào?"),List.of("Chưa kiểm tra được ảnh hưởng của từng bộ lọc; Jobi không tự bỏ điều kiện để tạo kết quả."));
        }
    }
    private Filters without(Filters f,Field field){
        String q=field==Field.QUERY?null:field==Field.EXPERIENCE?JobiSearchTerms.withoutExperience(f.q()):f.q();
        return new Filters(q,field==Field.CATEGORY?null:f.categoryId(),field==Field.COMPANY?null:f.companyId(),
                field==Field.LOCATION?null:f.location(),field==Field.EMPLOYMENT_TYPE?null:f.employmentType(),
                field==Field.WORKPLACE_TYPE?null:f.workplaceType(),field==Field.SALARY?null:f.salaryMin(),
                field==Field.SALARY?null:f.salaryMax(),field==Field.SALARY?null:f.currency(),field==Field.SKILLS?List.of():f.skillIds());
    }
    private String question(Field field){return switch(field){
        case LOCATION->"Không giới hạn địa điểm nữa";case SALARY->"Bỏ điều kiện lương";case EXPERIENCE->"Bỏ điều kiện kinh nghiệm";
        case CATEGORY->"Bỏ điều kiện ngành nghề";case SKILLS->"Bỏ điều kiện kỹ năng";case COMPANY->"Bỏ điều kiện công ty";
        case WORKPLACE_TYPE->"Bỏ điều kiện hình thức làm việc";case EMPLOYMENT_TYPE->"Bỏ điều kiện loại hình";case QUERY->"Bỏ điều kiện từ khóa";
    };}
    public static String message(SearchStatus status){return switch(status){
        case MATCH->"Mình tìm được một số vị trí liên quan. Bạn tham khảo các công việc dưới đây nhé!";
        case NEAR->"Mình tìm được một số vị trí gần phù hợp. Có mong muốn chưa được xác nhận đầy đủ; bạn xem lưu ý ở các tin bên dưới nhé.";
        case NO_MATCH->"Hiện mình chưa tìm được công việc đáp ứng đầy đủ yêu cầu của bạn. Bạn có thể chọn một gợi ý bên dưới để mở rộng điều kiện tìm kiếm.";
        case INCOMPLETE->"Một phần tìm kiếm đang không sẵn sàng hoặc dữ liệu chưa đủ để xác minh. Điều này chưa đủ để kết luận hệ thống không có việc phù hợp. Hãy xem cảnh báo, thử lại sau hoặc chủ động điều chỉnh tiêu chí.";
    };}
    public static String introduction(SearchStatus status,int count,JobiConversationContextService.State state){
        if(status!=SearchStatus.MATCH)return message(status);
        String subject=state.filters().q();
        if(subject==null||subject.isBlank())subject=String.join(", ",state.keywords());
        subject=JobiText.limitBytes(JobiText.clean(subject),160);
        String city=state.filters().location();
        return "Mình tìm được "+count+" vị trí"+(subject.isBlank()?"":" liên quan đến "+subject)
                +(city==null||city.isBlank()?"":" tại "+JobiText.limitBytes(JobiText.clean(city),100))
                +". Bạn tham khảo các công việc dưới đây nhé!";
    }
}
