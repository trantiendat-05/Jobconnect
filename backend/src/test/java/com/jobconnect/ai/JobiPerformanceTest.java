package com.jobconnect.ai;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class JobiPerformanceTest {
    @Test void safeServerTimingContainsOnlyStaticStageNamesAndDurations(){try(var sample=JobiPerformance.start()){assertEquals(7,JobiPerformance.measure("retrieve",()->7));JobiPerformance.record("unsafe;secret=abc",99);String header=sample.header();assertTrue(header.contains("retrieve;dur="));assertTrue(header.contains("total;dur="));assertFalse(header.contains("secret"));}}
    @Test void closedRequestDoesNotLeakTimingIntoTheNextRequest(){try(var a=JobiPerformance.start()){JobiPerformance.record("first_request",1);}try(var b=JobiPerformance.start()){assertFalse(b.header().contains("first_request"));}}
}
