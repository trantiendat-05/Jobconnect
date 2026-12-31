package com.jobconnect.ai;

import java.util.*;

/** Test-only scoring against an independently reviewed, complete relevant-ID set. */
final class JobiEvaluationMetrics {
    record Score(int relevant,int returned,int truePositives,double precisionAtK,double recallAtK){
        boolean meetsTopK(int k){return returned==Math.min(k,relevant)&&truePositives==Math.min(k,relevant);}
    }
    static Score score(Set<UUID> relevant,List<UUID> actual,int k){
        if(k<1||relevant.isEmpty())throw new IllegalArgumentException("A positive K and a nonempty labelled relevant set are required");
        var top=actual.stream().limit(k).toList();
        long correct=top.stream().distinct().filter(relevant::contains).count();
        return new Score(relevant.size(),top.size(),(int)correct,top.isEmpty()?0d:(double)correct/top.size(),(double)correct/relevant.size());
    }
}
