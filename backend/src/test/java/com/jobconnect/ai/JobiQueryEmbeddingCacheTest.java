package com.jobconnect.ai;

import com.jobconnect.common.service.DomainException;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;

class JobiQueryEmbeddingCacheTest {
    private static float[] vector(){float[] value=new float[768];value[0]=1;return value;}
    private static final class MutableClock extends Clock {
        private Instant now=JobiFixtures.NOW;
        @Override public ZoneId getZone(){return ZoneOffset.UTC;}@Override public Clock withZone(ZoneId zone){return this;}@Override public Instant instant(){return now;}
    }
    @Test void repeatedPublicQueryEmbedsOnceAndReturnsDefensiveCopies(){var clock=new MutableClock();var cache=new JobiQueryEmbeddingCache(clock);AtomicInteger calls=new AtomicInteger();var a=cache.get("Việc làm Java",clock.instant().plusSeconds(10),()->{calls.incrementAndGet();return vector();});a[0]=99;var b=cache.get("Việc làm Java",clock.instant().plusSeconds(10),()->{calls.incrementAndGet();return vector();});assertEquals(1,calls.get());assertEquals(1,b[0]);}
    @Test void expiryAndCapacityAreBounded(){var clock=new MutableClock();var cache=new JobiQueryEmbeddingCache(clock,2,Duration.ofSeconds(5));AtomicInteger calls=new AtomicInteger();java.util.function.Supplier<float[]> load=()->{calls.incrementAndGet();return vector();};for(String q:new String[]{"A","B","A","C","B"})cache.get(q,clock.instant().plusSeconds(10),load);assertEquals(4,calls.get());clock.now=clock.now.plusSeconds(6);cache.get("B",clock.instant().plusSeconds(10),load);assertEquals(5,calls.get());}
    @Test void failedOrInvalidEmbeddingsAreNeverCached(){var clock=new MutableClock();var cache=new JobiQueryEmbeddingCache(clock);assertThrows(DomainException.class,()->cache.get("Java",clock.instant().plusSeconds(10),()->{throw new DomainException(429,"limited");}));assertThrows(IllegalArgumentException.class,()->cache.get("Java",clock.instant().plusSeconds(10),()->new float[768]));assertEquals(1,cache.get("Java",clock.instant().plusSeconds(10),JobiQueryEmbeddingCacheTest::vector)[0]);}
    @Test void identicalConcurrentPublicQueriesShareOneProviderCall()throws Exception{
        var clock=new MutableClock();var cache=new JobiQueryEmbeddingCache(clock);var entered=new CountDownLatch(1);var release=new CountDownLatch(1);AtomicInteger calls=new AtomicInteger();var pool=Executors.newFixedThreadPool(2);
        try{var first=pool.submit(()->cache.get("Java",clock.instant().plusSeconds(10),()->{calls.incrementAndGet();entered.countDown();try{release.await(5,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}return vector();}));assertTrue(entered.await(5,TimeUnit.SECONDS));var second=pool.submit(()->cache.get("Java",clock.instant().plusSeconds(10),()->{calls.incrementAndGet();return vector();}));release.countDown();assertEquals(1,first.get(5,TimeUnit.SECONDS)[0]);assertEquals(1,second.get(5,TimeUnit.SECONDS)[0]);assertEquals(1,calls.get());}finally{release.countDown();pool.shutdownNow();}
    }
}
