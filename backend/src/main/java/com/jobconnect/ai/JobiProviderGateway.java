package com.jobconnect.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.genai.errors.ApiException;
import com.jobconnect.ai.JobiDtos.*;
import com.jobconnect.common.service.DomainException;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.google.genai.text.GoogleGenAiTextEmbeddingOptions;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import java.time.Clock;
import java.time.Instant;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;

@Service
@ConditionalOnProperty(prefix="jobconnect.ai",name="enabled",havingValue="true")
public class JobiProviderGateway implements AutoCloseable {
    private static final String ADVICE_SCHEMA="""
        {"type":"object","properties":{"text":{"type":"string"},
        "suggestedQuestions":{"type":"array","items":{"type":"string"}}},
        "required":["text","suggestedQuestions"]}
        """;
    static final class ProviderFailure extends DomainException {
        private final String safeCode;
        final long retrySeconds;
        boolean providerRejected(){return safeCode.startsWith("PROVIDER_HTTP_");}
        ProviderFailure(int status,String message,String safeCode,long retrySeconds){
            super(status,message);this.safeCode=safeCode;this.retrySeconds=retrySeconds;
        }
    }
    private final ConcurrentMap<String,Instant> cooldown=new ConcurrentHashMap<>();
    private UUID reserve(UUID owner,boolean indexing,String kind,Instant deadline){
        String family=kind.equals("CHAT")?"CHAT":"EMBED";
        Instant now=clock.instant();
        if(!now.isBefore(deadline))throw new DomainException(504,"Jobi đã hết thời gian xử lý.");
        Instant until=cooldown.getOrDefault(family,Instant.MIN);
        if(now.isBefore(until))throw new ProviderFailure(429,"Jobi đang chờ hạn mức dịch vụ. Vui lòng thử lại sau.",
                "COOLDOWN",Math.max(1,Duration.between(now,until).toSeconds()+1));
        try{return JobiPerformance.measure("quota",()->usage.reserve(owner,indexing,kind));}
        catch(JobiUsageService.DailyLimit limit){
            cooldown.put(family,limit.reset);
            throw limit;
        }
    }
    private void pause(String family,ProviderFailure error){
        long seconds=Math.max(error.retrySeconds,error.getStatus()==429?60:0);
        if(seconds>0)cooldown.merge(family,clock.instant().plusSeconds(seconds),(a,b)->a.isAfter(b)?a:b);
    }
    static long retryDelay(String value,Instant now){
        if(value==null)return 0;
        try{return Math.max(0,Math.min(Integer.MAX_VALUE,Long.parseLong(value.trim())));}
        catch(NumberFormatException ignored){
            try{
                Instant date=java.time.ZonedDateTime.parse(value.trim(),java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
                return Math.max(0,Math.min(Integer.MAX_VALUE,date.getEpochSecond()-now.getEpochSecond()));
            }catch(java.time.DateTimeException invalid){return 0;}
        }
    }
    private final ChatClient chat;private final JobiGeminiEmbeddingModel embedding;private final JobiUsageService usage;private final ObjectMapper json;private final Clock clock;
    private final ThreadPoolExecutor executor=new ThreadPoolExecutor(4,4,30,TimeUnit.SECONDS,new ArrayBlockingQueue<>(8),r->{Thread t=new Thread(r,"jobi-provider");t.setDaemon(true);return t;},new ThreadPoolExecutor.AbortPolicy());
    public JobiProviderGateway(ChatClient chat,JobiGeminiEmbeddingModel embedding,JobiUsageService usage,ObjectMapper json,Clock clock){this.chat=chat;this.embedding=embedding;this.usage=usage;this.json=json;this.clock=clock;}
    private <T>T within(Instant deadline,Supplier<T> action){
        long remaining=Duration.between(clock.instant(),deadline).toMillis();if(remaining<=0)throw new DomainException(504,"Jobi đã hết thời gian xử lý.");
        Future<T> result;try{result=executor.submit(action::get);}catch(RejectedExecutionException e){throw new DomainException(429,"Jobi đang bận. Vui lòng thử lại sau.");}
        try{return result.get(remaining,TimeUnit.MILLISECONDS);}
        catch(TimeoutException e){result.cancel(true);throw new DomainException(504,"Jobi phản hồi chậm. Vui lòng thử lại sau.");}
        catch(InterruptedException e){result.cancel(true);Thread.currentThread().interrupt();throw new DomainException(503,"Lượt xử lý đã bị gián đoạn.");}
        catch(ExecutionException e){Throwable cause=e.getCause();if(cause instanceof DomainException de)throw de;
            int code=0;long delay=0;
            for(;cause!=null;cause=cause.getCause()){
                if(cause instanceof ApiException api)code=api.code();
                if(cause instanceof org.springframework.web.client.RestClientResponseException http){
                    code=http.getStatusCode().value();
                    if(http.getResponseHeaders()!=null)delay=retryDelay(http.getResponseHeaders().getFirst("Retry-After"),clock.instant());
                }
                if(cause instanceof java.net.SocketTimeoutException||cause instanceof java.net.http.HttpTimeoutException)
                    throw new DomainException(504,"Jobi phản hồi chậm. Vui lòng thử lại sau.");
            }
            throw new ProviderFailure(code==429?429:503,code==429?"Gemini Free Tier đang giới hạn lượt gọi. Vui lòng thử lại sau.":"Dịch vụ Gemini tạm thời không sẵn sàng.",
                    code==0?"ADAPTER_FAILURE":"PROVIDER_HTTP_"+code,delay);}
    }
    public <T>T chat(UUID turn,String policy,Object payload,Class<T> type,Instant deadline){
        ensureNoTransaction();
        for(int attempt=0;;attempt++){
            try{return chatAttempt(turn,policy,payload,type,deadline);}
            catch(ProviderFailure failure){
                pause("CHAT",failure);
                // Only retry an explicit unavailable response. Never replay an ambiguous timeout or a 429.
                long wait=Math.max(500L,failure.retrySeconds*1000L);
                if(attempt>=1||!"PROVIDER_HTTP_503".equals(failure.safeCode)||wait>2000
                        ||Duration.between(clock.instant(),deadline).toMillis()<wait+5000)throw failure;
                try{Thread.sleep(wait);}catch(InterruptedException interrupted){Thread.currentThread().interrupt();throw failure;}
            }
        }
    }
    private <T>T chatAttempt(UUID turn,String policy,Object payload,Class<T> type,Instant deadline){
        UUID call=reserve(turn,false,"CHAT",deadline);Integer input=null,output=null;boolean success=false;String outcome="FAILED_OR_UNKNOWN";
        try{
            String body;try{body=json.writeValueAsString(payload);}catch(Exception e){throw new DomainException(400,"Không thể chuẩn hóa câu hỏi.");}
            if(body.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>28000)throw new DomainException(400,"Ngữ cảnh trò chuyện quá dài. Hãy rút gọn câu hỏi.");
            var options=GoogleGenAiChatOptions.builder().responseMimeType("application/json")
                    .internalToolExecutionEnabled(false).googleSearchRetrieval(false).includeThoughts(false);
            if(type==Advice.class)options.responseSchema(ADVICE_SCHEMA);
            ChatResponse response=JobiPerformance.measure("chat_http",()->within(deadline,()->chat.prompt().system(policy).user(body)
                    .options(options.build()).call().chatResponse()));
            if(response==null||response.getResult()==null)throw new DomainException(502,"Jobi chưa tạo được câu trả lời hợp lệ.");
            input=response.getMetadata().getUsage().getPromptTokens();output=response.getMetadata().getUsage().getCompletionTokens();
            String answer=response.getResult().getOutput().getText();
            if(answer==null||answer.length()>12000){outcome="INVALID_LENGTH";throw new DomainException(502,"Phản hồi AI không hợp lệ.");}
            T value;try{value=json.readValue(answer,type);}catch(Exception e){outcome="INVALID_JSON";throw new DomainException(502,"Jobi không trả về đúng định dạng an toàn. Vui lòng thử lại.");}
            success=true;return value;
        }catch(ProviderFailure e){outcome=e.safeCode;throw e;}
        catch(DomainException e){if(e.getStatus()==504)outcome="TIMEOUT";throw e;}
        finally{usage.complete(turn,false,call,success?"SUCCEEDED":outcome,input,output);}
    }
    public List<float[]> embed(UUID owner,boolean indexing,List<String> texts,Instant deadline){
        ensureNoTransaction();
        UUID call=reserve(owner,indexing,indexing?"DOCUMENT_EMBED":"QUERY_EMBED",deadline);boolean success=false;String outcome="FAILED_OR_UNKNOWN";
        try{
            var options=GoogleGenAiTextEmbeddingOptions.builder().taskType(indexing?GoogleGenAiTextEmbeddingOptions.TaskType.RETRIEVAL_DOCUMENT:GoogleGenAiTextEmbeddingOptions.TaskType.RETRIEVAL_QUERY).build();
            var response=within(deadline,()->embedding.call(new EmbeddingRequest(texts,options)));
            var result=response.getResults().stream().map(e->e.getOutput()).toList();success=true;return result;
        }catch(ProviderFailure e){pause("EMBED",e);outcome=e.safeCode;throw e;}
        catch(DomainException e){if(e.getStatus()==504)outcome="TIMEOUT";throw e;}
        finally{usage.complete(owner,indexing,call,success?"SUCCEEDED":outcome,null,null);}
    }
    @Override public void close(){executor.shutdownNow();}
    private void ensureNoTransaction(){if(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())throw new IllegalStateException("Provider calls must run outside database transactions");}
}
