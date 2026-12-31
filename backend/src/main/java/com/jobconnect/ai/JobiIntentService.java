package com.jobconnect.ai;

import com.jobconnect.ai.JobiDtos.Filters;
import com.jobconnect.ai.JobiDtos.Intent;
import com.jobconnect.ai.JobiDtos.StartedTurn;
import com.jobconnect.common.service.DomainException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Objects;
import java.util.Set;

/** Intent routing is independent of retrieval. Model output cannot implicitly enable a search. */
@Service
@ConditionalOnProperty(prefix = "jobconnect.ai", name = "enabled", havingValue = "true")
public class JobiIntentService {
    public enum Action { NONE, SEARCH, JOB_DETAIL, COMPANY_QA, COMPARE, SKILL_DEMAND, CLARIFY }

    /** Provider-only contract; not persisted or exposed as the public chat API. */
    public record Classification(JobiIntent intent, JobiIntent resolvedIntent, Action action, Intent criteria,JobiQueryPlanner.Edit edit) {
        public Classification(JobiIntent intent,JobiIntent resolvedIntent,Action action,Intent criteria){this(intent,resolvedIntent,action,criteria,null);}
    }

    public record Decision(JobiIntent intent, JobiIntent resolvedIntent, Action action, Intent criteria,JobiQueryPlanner.Edit edit) {
        public Decision(JobiIntent intent,JobiIntent resolvedIntent,Action action,Intent criteria){this(intent,resolvedIntent,action,criteria,null);}
        public JobiIntent effectiveIntent() { return intent == JobiIntent.FOLLOW_UP ? resolvedIntent : intent; }
        public boolean needsData() { return action != Action.NONE && action != Action.CLARIFY; }
    }

    private final JobiProviderGateway provider;

    public JobiIntentService(JobiProviderGateway provider) { this.provider = provider; }

    public Optional<Decision> local(String question) {
        String text = normalized(question);
        if (text.matches("(?:(?:xin chao|chao|hello|hi)(?: jobi)?(?: ban la ai| who are you)?|ban la ai|who are you|gioi thieu ve ban)"))
            return Optional.of(simple(JobiIntent.GENERAL_CHAT, question));
        if (text.matches("(?:jobi la gi|jobi lam duoc gi|ban giup duoc gi|ban co the giup gi|huong dan su dung jobconnect|how to use jobconnect)"))
            return Optional.of(simple(JobiIntent.PLATFORM_HELP, question));
        if (text.matches("(?:cach|huong dan|lam sao de|lam the nao de) (?:toi )?(?:tai len cv|upload cv|tai cv len|xoa cv|chon cv mac dinh|ung tuyen|rut don|luu viec lam|bo luu viec lam|doi mat khau|doi email|cap nhat ho so)(?: tren jobconnect)?"))
            return Optional.of(simple(JobiIntent.PLATFORM_HELP, question));

        // Multi-purpose questions and references to actual listings need contextual classification.
        if (text.matches(".*\\b(?:dang tuyen|tin tuyen dung|tin nay|job nay|vi tri nay|cong viec nay|cong ty|jobconnect|tim viec|tim job|tim cong viec|tim viec lam|goi y viec lam|thu hai|thu nhat)\\b.*")
                || text.matches(".*\\b(?:tim|goi y|co)\\b.{0,60}\\b(?:viec|job|tin tuyen)\\b.*"))
            return Optional.empty();
        if (text.matches(".*\\b(?:cv|ho so xin viec|resume)\\b.*")
                && text.matches(".*\\b(?:viet|cai thien|trinh bay|chinh sua|bo cuc|write|writing|improve|format)\\b.*"))
            return Optional.of(simple(JobiIntent.CV_ADVICE, question));
        if (text.matches(".*\\b(?:cau hoi phong van|chuan bi phong van|luyen phong van|interview questions|prepare for an interview|interview preparation)\\b.*"))
            return Optional.of(simple(JobiIntent.INTERVIEW_PREPARATION, question));
        if (text.matches(".*\\b(?:thuong luong|dam phan|deal luong|negotiate|negotiating|negotiation)\\b.*")
                && text.matches(".*\\b(?:luong|salary|compensation)\\b.*"))
            return Optional.of(simple(JobiIntent.SALARY_ADVICE, question));
        if (text.matches(".*\\b(?:can hoc|nen hoc|lo trinh hoc|lo trinh nghe nghiep|learning path|career roadmap|should i learn)\\b.*")
                || text.matches(".*\\bchua co kinh nghiem\\b.*\\bnen ung tuyen\\b.*"))
            return Optional.of(simple(JobiIntent.CAREER_ADVICE, question));
        return Optional.empty();
    }

    public Decision classify(StartedTurn turn, String question, List<Map<String, String>> history, Filters prior) {
        Classification result = provider.chat(turn.id(), JobiPrompts.CLASSIFY,
                Map.of("question", question, "history", history, "previousFilters", prior),
                Classification.class, turn.deadline());
        return checked(result);
    }

    public Decision fast(Intent intent) {
        if (intent == null || intent.intent() == null) throw invalid();
        return switch (intent.intent()) {
            case "JOB_SEARCH" -> data(JobiIntent.JOB_SEARCH, Action.SEARCH, intent);
            case "SKILL_ADVICE" -> data(JobiIntent.CAREER_ADVICE, Action.SKILL_DEMAND, intent);
            case "COMPARE" -> data(JobiIntent.JOB_DETAIL, Action.COMPARE, intent);
            case "COMPANY_QA" -> data(JobiIntent.JOB_DETAIL, Action.COMPANY_QA, intent);
            case "CV_ADVICE" -> simple(JobiIntent.CV_ADVICE, intent.query());
            case "INTERVIEW_PREPARATION" -> simple(JobiIntent.INTERVIEW_PREPARATION, intent.query());
            case "CAREER_ADVICE" -> simple(JobiIntent.CAREER_ADVICE, intent.query());
            default -> throw invalid();
        };
    }

    public Decision comparison(String question) {
        return checked(new Classification(JobiIntent.FOLLOW_UP, JobiIntent.JOB_DETAIL, Action.COMPARE,
                criteria("COMPARE", question, true)));
    }

    private Decision simple(JobiIntent intent, String question) {
        return checked(new Classification(intent, null, Action.NONE, criteria(intent.name(), question, false)));
    }

    private Decision data(JobiIntent intent, Action action, Intent criteria) {
        return checked(new Classification(intent, null, action, criteria));
    }

    Decision checked(Classification result) {
        if (result == null || result.intent() == null || result.action() == null) throw invalid();
        if(result.edit()!=null){
            var edit=result.edit();
            if(edit.mode()==null||edit.clearFields()!=null&&(edit.clearFields().size()>JobiQueryPlanner.Field.values().length||edit.clearFields().stream().anyMatch(Objects::isNull))
                    ||edit.resultOrdinal()!=null&&(edit.resultOrdinal()<0||edit.resultOrdinal()>20)
                    ||edit.mode()==JobiQueryPlanner.Mode.RESET&&(edit.resultOrdinal()!=null||edit.higherSalary())
                    ||edit.resultOrdinal()!=null&&result.action()!=Action.JOB_DETAIL
                    ||edit.higherSalary()&&result.action()!=Action.SEARCH)throw invalid();
        }
        JobiIntent effective = result.intent() == JobiIntent.FOLLOW_UP ? result.resolvedIntent() : result.intent();
        if (effective == null || effective == JobiIntent.FOLLOW_UP) {
            if (result.intent() == JobiIntent.FOLLOW_UP && result.action() == Action.CLARIFY)
                return new Decision(result.intent(), null, Action.CLARIFY, criteria("FOLLOW_UP", null, true),result.edit());
            throw invalid();
        }
        if (result.intent() != JobiIntent.FOLLOW_UP && result.resolvedIntent() != null && result.resolvedIntent() != result.intent()) throw invalid();
        Set<Action> allowed = switch (effective) {
            case GENERAL_CHAT, PLATFORM_HELP, OUT_OF_SCOPE -> Set.of(Action.NONE);
            case JOB_SEARCH -> Set.of(Action.SEARCH, Action.CLARIFY);
            case JOB_DETAIL -> Set.of(Action.JOB_DETAIL, Action.COMPANY_QA, Action.COMPARE, Action.CLARIFY);
            case CAREER_ADVICE -> Set.of(Action.NONE, Action.SKILL_DEMAND, Action.CLARIFY);
            case CV_ADVICE, INTERVIEW_PREPARATION -> Set.of(Action.NONE, Action.JOB_DETAIL, Action.CLARIFY);
            case SALARY_ADVICE -> Set.of(Action.NONE, Action.SEARCH, Action.JOB_DETAIL, Action.COMPARE, Action.CLARIFY);
            default -> Set.of();
        };
        if (!allowed.contains(result.action())) throw invalid();
        Intent input = result.criteria();
        if (input == null && result.action() != Action.NONE && result.action() != Action.CLARIFY) throw invalid();
        if (input == null) input = criteria(effective.name(), null, false);
        String legacyAction = switch (result.action()) {
            case SEARCH -> "JOB_SEARCH";
            case COMPANY_QA -> "COMPANY_QA";
            case COMPARE -> "COMPARE";
            case SKILL_DEMAND -> "SKILL_ADVICE";
            case JOB_DETAIL -> "JOB_DETAIL";
            default -> effective.name();
        };
        // Ignore criteria.intent supplied by the model; the validated action determines the data path.
        var safe = new Intent(legacyAction, input.query(), input.keywords() == null ? List.of() : input.keywords(),
                input.location(), input.categoryName(), input.companyName(), input.skillNames() == null ? List.of() : input.skillNames(),
                input.workplaceType(), input.employmentType(), input.salaryMin(), input.salaryMax(), input.currency(),
                result.edit()!=null?result.edit().mode()==JobiQueryPlanner.Mode.CONTINUE:result.intent() == JobiIntent.FOLLOW_UP || input.followUp());
        return new Decision(result.intent(), result.resolvedIntent(), result.action(), safe,result.edit());
    }

    private static Intent criteria(String type, String query, boolean followUp) {
        return new Intent(type, query, List.of(), null, null, null, List.of(), null, null, null, null, null, followUp);
    }

    private static String normalized(String question) {
        return JobiText.fold(question).replaceAll("[!?.,;:]+", " ").replaceAll("\\s+", " ").strip();
    }

    private static DomainException invalid() {
        return new DomainException(502, "Jobi chưa xác định được mục đích câu hỏi an toàn. Bạn hãy diễn đạt rõ hơn.");
    }

    public String platformHelp(String question) {
        String text = normalized(question);
        if (text.contains("mat khau") || text.contains("password"))
            return "Bạn mở Khu vực của tôi, vào cài đặt tài khoản và chọn đổi mật khẩu. Nhập mật khẩu hiện tại, mật khẩu mới rồi xác nhận. Không gửi mật khẩu vào cuộc trò chuyện này.";
        if (text.contains("email"))
            return "Bạn cập nhật email trong cài đặt tài khoản của chính mình. Email mới phải chưa được sử dụng; nếu hệ thống báo trùng, hãy chọn email khác. Không gửi thông tin đăng nhập cho Jobi.";
        if (text.contains("rut don"))
            return "Trong lịch sử ứng tuyển, mở đơn của bạn và chọn rút đơn. Chỉ rút được khi đơn đang chờ hoặc đang được xem xét; đơn đã chấp nhận, từ chối hoặc đã rút không thể chuyển lại.";
        if (text.contains("cv"))
            return "Bạn quản lý CV trong Khu vực của tôi: tải lên, đổi tên, chọn CV mặc định hoặc tải xuống CV của mình. Không xóa được CV đã dùng ứng tuyển. Nếu xóa CV mặc định mà còn CV khác, hãy chọn CV khác làm mặc định trước. Jobi không đọc hoặc tải CV thay bạn.";
        if (text.contains("ung tuyen"))
            return "Bạn mở chi tiết một việc làm đang tuyển, chọn ứng tuyển và dùng CV thuộc tài khoản của mình. Mỗi việc chỉ được ứng tuyển một lần; tin đã đóng, bị ẩn hoặc hết hạn không nhận đơn. Theo dõi kết quả trong lịch sử ứng tuyển.";
        if (text.contains("luu"))
            return "Bạn dùng nút lưu trên tin tuyển dụng rồi xem lại trong mục việc làm đã lưu của Khu vực của tôi. Có thể bỏ lưu tại đó. Jobi chỉ gợi ý, không tự lưu hoặc bỏ lưu thay bạn.";
        return "Mình là Jobi, trợ lý của JobConnect. Bạn có thể tìm việc, xem công ty, lưu tin và ứng tuyển bằng CV của mình; quản lý hồ sơ, kỹ năng, CV và lịch sử ứng tuyển trong Khu vực của tôi. Mình cũng hỗ trợ tư vấn CV, lộ trình học và chuẩn bị phỏng vấn. Bạn muốn hướng dẫn thao tác nào?";
    }
}
