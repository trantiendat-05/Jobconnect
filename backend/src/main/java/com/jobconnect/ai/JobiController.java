package com.jobconnect.ai;

import com.jobconnect.ai.JobiDtos.*;
import com.jobconnect.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@Validated
@Tag(name="Jobi AI",description="Trợ lý tìm việc, chỉ Candidate đã đăng nhập")
@RequestMapping("/api/v1/ai/conversations")
@ConditionalOnProperty(prefix="jobconnect.ai",name="enabled",havingValue="true")
public class JobiController {
    private final JobiChatService chat;
    public JobiController(JobiChatService chat){this.chat=chat;}
    @PostMapping @ResponseStatus(HttpStatus.CREATED) public Conversation create(@AuthenticationPrincipal AuthenticatedUser user){return chat.create(user);}
    @GetMapping public Page<Conversation> list(@AuthenticationPrincipal AuthenticatedUser user,@RequestParam(defaultValue="0") @Min(0) @Max(100000) int page,@RequestParam(defaultValue="20") @Min(1) @Max(50) int size){return chat.list(user,page,size);}
    @GetMapping("/{conversationId}/messages") public Page<Message> messages(@AuthenticationPrincipal AuthenticatedUser user,@PathVariable UUID conversationId,@RequestParam(defaultValue="0") @Min(0) @Max(100000) int page,@RequestParam(defaultValue="20") @Min(1) @Max(50) int size){return chat.messages(user,conversationId,page,size);}
    @PostMapping("/{conversationId}/messages") public Turn send(@AuthenticationPrincipal AuthenticatedUser user,@PathVariable UUID conversationId,@Valid @RequestBody ChatRequest request,jakarta.servlet.http.HttpServletResponse response){try(var sample=JobiPerformance.start()){var turn=chat.send(user,conversationId,request);response.setHeader("Server-Timing",sample.header());return turn;}}
    @GetMapping("/{conversationId}/turns/{clientRequestId}") public Turn status(@AuthenticationPrincipal AuthenticatedUser user,@PathVariable UUID conversationId,@PathVariable UUID clientRequestId){return chat.getTurn(user,conversationId,clientRequestId);}
    @DeleteMapping("/{conversationId}") @ResponseStatus(HttpStatus.NO_CONTENT) public void delete(@AuthenticationPrincipal AuthenticatedUser user,@PathVariable UUID conversationId){chat.delete(user,conversationId);}
    @DeleteMapping @ResponseStatus(HttpStatus.NO_CONTENT) public void deleteAll(@AuthenticationPrincipal AuthenticatedUser user){chat.deleteAll(user);}
}
