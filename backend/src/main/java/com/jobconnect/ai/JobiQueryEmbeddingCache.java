package com.jobconnect.ai;

import com.jobconnect.common.service.DomainException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.concurrent.*;
import java.util.function.Supplier;

/** Bounded local cache only for canonical public catalog searches; never cache profile/chat text or Job results. */
@Component
@ConditionalOnProperty(prefix="jobconnect.ai",name="enabled",havingValue="true")
public class JobiQueryEmbeddingCache {
    private record Entry(float[] vector, Instant expiresAt) { }
    private final Clock clock;
    private final int capacity;
    private final Duration ttl;
    private final LinkedHashMap<String, Entry> entries = new LinkedHashMap<>(16, .75f, true);
    private final ConcurrentHashMap<String, CompletableFuture<float[]>> pending = new ConcurrentHashMap<>();
    @org.springframework.beans.factory.annotation.Autowired
    public JobiQueryEmbeddingCache(Clock clock) { this(clock, 128, Duration.ofMinutes(15)); }
    JobiQueryEmbeddingCache(Clock clock, int capacity, Duration ttl) { this.clock=clock;this.capacity=capacity;this.ttl=ttl; }
    public float[] get(String canonicalPublicQuery, Instant deadline, Supplier<float[]> loader) {
        String key = JobiText.hash(JobiDocumentBuilder.INDEX_VERSION + "|" + canonicalPublicQuery);
        synchronized(entries) {
            Entry entry=entries.get(key);
            if(entry!=null && entry.expiresAt().isAfter(clock.instant())) { JobiPerformance.record("query_cache_hit",0);return entry.vector().clone(); }
            entries.remove(key);
        }
        var own = new CompletableFuture<float[]>();var previous=pending.putIfAbsent(key,own);
        if(previous!=null) {
            try { JobiPerformance.record("query_cache_shared",0);return previous.get(Math.max(1,Duration.between(clock.instant(),deadline).toMillis()),TimeUnit.MILLISECONDS).clone(); }
            catch(InterruptedException e){Thread.currentThread().interrupt();throw new DomainException(503,"Lượt tìm kiếm đã bị gián đoạn.");}
            catch(TimeoutException e){throw new DomainException(504,"Đã hết thời gian chờ tìm kiếm.");}
            catch(ExecutionException e){if(e.getCause() instanceof RuntimeException cause)throw cause;throw new DomainException(503,"Embedding chưa sẵn sàng.");}
        }
        try {
            JobiPerformance.record("query_cache_miss",0);float[] value=EmbeddingVectorValidator.normalize(loader.get(),768);
            synchronized(entries) {
                entries.put(key,new Entry(value.clone(),clock.instant().plus(ttl)));
                while(entries.size()>capacity)entries.remove(entries.keySet().iterator().next());
            }
            own.complete(value);return value.clone();
        } catch(RuntimeException e){own.completeExceptionally(e);throw e;}
        finally{pending.remove(key,own);}
    }
}
