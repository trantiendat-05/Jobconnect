package com.jobconnect.ai;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class JobiEvaluationMetricsTest {
    private final UUID a=UUID.randomUUID(),b=UUID.randomUUID(),c=UUID.randomUUID();
    @Test void emptyResultsAreAFalseNegativeRatherThanAPassingSearch(){var score=JobiEvaluationMetrics.score(Set.of(a,b),List.of(),5);assertEquals(0,score.precisionAtK());assertEquals(0,score.recallAtK());}
    @Test void recallUsesAllLabelledJobsNotOnlyReturnedJobs(){var score=JobiEvaluationMetrics.score(Set.of(a,b),List.of(a,c),5);assertEquals(.5,score.precisionAtK());assertEquals(.5,score.recallAtK());}
    @Test void duplicatesCannotInflateTruePositives(){var score=JobiEvaluationMetrics.score(Set.of(a,b),List.of(a,a,b),2);assertEquals(1,score.truePositives());assertEquals(.5,score.precisionAtK());assertEquals(.5,score.recallAtK());}
    @Test void rejectsUndefinedEmptyLabelScores(){assertThrows(IllegalArgumentException.class,()->JobiEvaluationMetrics.score(Set.of(),List.of(),5));}
    @Test void aPerfectTopFiveOutOfSixDoesNotRequireImpossibleFullRecall(){var ids=java.util.stream.IntStream.range(0,6).mapToObj(i->UUID.randomUUID()).toList();var score=JobiEvaluationMetrics.score(Set.copyOf(ids),ids.subList(0,5),5);assertEquals(5d/6d,score.recallAtK());assertEquals(1,score.precisionAtK());assertTrue(score.meetsTopK(5));}
}
