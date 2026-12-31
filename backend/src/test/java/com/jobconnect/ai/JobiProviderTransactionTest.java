package com.jobconnect.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JobiProviderTransactionTest {
    @Test void socketTimeoutIsNeverAutomaticallyResent(){
        var usage=mock(JobiUsageService.class);var chat=mock(ChatClient.class);
        var turn=UUID.randomUUID();
        when(chat.prompt()).thenThrow(new RuntimeException(new java.net.SocketTimeoutException()));
        try(var gateway=new JobiProviderGateway(chat,null,usage,new ObjectMapper(),Clock.systemUTC())){
            var failure=assertThrows(com.jobconnect.common.service.DomainException.class,
                    ()->gateway.chat(turn,"policy",Map.of(),Map.class,Instant.now().plusSeconds(20)));
            assertEquals(504,failure.getStatus());verify(chat).prompt();
            verify(usage).complete(eq(turn),eq(false),any(),eq("TIMEOUT"),isNull(),isNull());
        }
    }
    @Test void exhaustedEmbeddingFamilySkipsFurtherReservationsWithoutBlockingChat(){
        var usage=mock(JobiUsageService.class);var chat=mock(ChatClient.class);
        when(usage.reserve(any(),eq(false),eq("QUERY_EMBED"))).thenThrow(new JobiUsageService.DailyLimit(Instant.now().plusSeconds(200)));
        try(var gateway=new JobiProviderGateway(chat,null,usage,new ObjectMapper(),Clock.systemUTC())){
            for(boolean indexing:List.of(false,true)){
                var failure=assertThrows(com.jobconnect.common.service.DomainException.class,
                        ()->gateway.embed(UUID.randomUUID(),indexing,List.of("Java"),Instant.now().plusSeconds(10)));
                assertEquals(429,failure.getStatus());
            }
            verify(usage,times(1)).reserve(any(),anyBoolean(),anyString());
            when(usage.reserve(any(),eq(false),eq("CHAT"))).thenThrow(new com.jobconnect.common.service.DomainException(429,"chat"));
            assertThrows(com.jobconnect.common.service.DomainException.class,
                    ()->gateway.chat(UUID.randomUUID(),"policy",Map.of(),Map.class,Instant.now().plusSeconds(10)));
            verify(usage).reserve(any(),eq(false),eq("CHAT"));
        }
    }
    @Test void providerRetryAfterSupportsSecondsAndHttpDate(){
        Instant now=Instant.parse("2026-12-29T00:00:00Z");
        assertEquals(34,JobiProviderGateway.retryDelay("34",now));
        assertEquals(75,JobiProviderGateway.retryDelay("Tue, 29 Dec 2026 00:01:15 GMT",now));
        assertEquals(0,JobiProviderGateway.retryDelay("invalid",now));
    }
    @Test void retryIsBoundedAndChargedAgainstTheSameTurn(){
        var usage=mock(JobiUsageService.class);var chat=mock(ChatClient.class);
        var id=UUID.randomUUID();
        when(usage.reserve(id,false,"CHAT")).thenReturn(UUID.randomUUID(),UUID.randomUUID());
        when(chat.prompt()).thenThrow(new com.google.genai.errors.ApiException(503,"unavailable","busy"));
        try(var gateway=new JobiProviderGateway(chat,null,usage,new ObjectMapper(),Clock.systemUTC())){
            var failure=assertThrows(JobiProviderGateway.ProviderFailure.class,()->gateway.chat(id,"policy",Map.of(),Map.class,Instant.now().plusSeconds(12)));
            assertEquals(503,failure.getStatus());
            verify(usage,times(2)).reserve(id,false,"CHAT");
            verify(usage,times(2)).complete(eq(id),eq(false),any(),eq("PROVIDER_HTTP_503"),isNull(),isNull());
        }
    }
    @Test void provider429PausesBothEmbeddingPathsWithoutSpendingAgain(){
        var usage=mock(JobiUsageService.class);var model=mock(JobiGeminiEmbeddingModel.class);
        var headers=new org.springframework.http.HttpHeaders();headers.set("Retry-After","120");
        when(model.call(any(org.springframework.ai.embedding.EmbeddingRequest.class))).thenThrow(
            org.springframework.web.client.HttpClientErrorException.create(org.springframework.http.HttpStatus.TOO_MANY_REQUESTS,"busy",headers,null,null));
        try(var gateway=new JobiProviderGateway(null,model,usage,new ObjectMapper(),Clock.systemUTC())){
            for(boolean indexing:List.of(false,true)){
                var error=assertThrows(JobiProviderGateway.ProviderFailure.class,()->gateway.embed(UUID.randomUUID(),indexing,List.of("Java"),Instant.now().plusSeconds(12)));
                assertEquals(429,error.getStatus());assertTrue(error.retrySeconds>=119);
            }
            verify(usage,times(1)).reserve(any(),anyBoolean(),anyString());
        }
    }
    @Test void rejectsNetworkCallsWhenAnOuterDatabaseTransactionIsActive(){
        var usage=mock(JobiUsageService.class);var chat=mock(ChatClient.class);var embedding=mock(JobiGeminiEmbeddingModel.class);
        try(var provider=new JobiProviderGateway(chat,embedding,usage,new ObjectMapper(),Clock.systemUTC())){
            TransactionSynchronizationManager.setActualTransactionActive(true);
            try{
                assertThrows(IllegalStateException.class,()->provider.embed(UUID.randomUUID(),false,List.of("Java"),Instant.now().plusSeconds(20)));
                assertThrows(IllegalStateException.class,()->provider.chat(UUID.randomUUID(),"policy",Map.of(),JobiDtos.Intent.class,Instant.now().plusSeconds(20)));
                verifyNoInteractions(usage,chat,embedding);
            }finally{TransactionSynchronizationManager.setActualTransactionActive(false);}
        }
    }
}
