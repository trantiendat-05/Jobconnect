package com.jobconnect.ai;

import com.jobconnect.ai.JobiDtos.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;

/** Deterministic relevance evidence; scores are ordering signals, never recruitment probabilities. */
@Component
@ConditionalOnProperty(prefix="jobconnect.ai",name="enabled",havingValue="true")
public class JobiSearchRanker {
    public record Evidence(int matched,int requested,int title,int skills,int requirements,int description,boolean salaryVerified) {
        public int literalScore(){return title*8+skills*6+requirements*3+description;}
        public boolean near(){return !salaryVerified||requested>0&&matched<requested;}
    }
    public Evidence evidence(JobSnapshot j,Filters f,List<String> keywords){
        int matched=0,title=0,skills=0,requirements=0,description=0;
        var terms=terms(keywords);
        for(String term:terms){
            boolean t=contains(j.title(),term),s=j.skills().stream().anyMatch(skill->contains(skill.name(),term)),
                    r=contains(j.requirements(),term),d=contains(j.description(),term);
            if(t||s||r||d)matched++;if(t)title++;if(s)skills++;if(r)requirements++;if(d)description++;
        }
        boolean salary=f.salaryMin()==null&&f.salaryMax()==null
                ||f.currency()!=null&&j.currency()!=null&&f.currency().equalsIgnoreCase(j.currency())
                &&(f.salaryMin()==null||j.salaryMax()!=null)&&(f.salaryMax()==null||j.salaryMin()!=null);
        return new Evidence(matched,terms.size(),title,skills,requirements,description,salary);
    }
    public Comparator<JobSnapshot> order(Filters filters,List<String> keywords,Map<UUID,Double> fusion){
        var requestCache=new HashMap<UUID,Evidence>();
        java.util.function.Function<JobSnapshot,Evidence> matched=j->requestCache.computeIfAbsent(j.id(),id->evidence(j,filters,keywords));
        return Comparator.<JobSnapshot,Boolean>comparing(j->matched.apply(j).salaryVerified()).reversed()
                .thenComparing(Comparator.comparingInt((JobSnapshot j)->matched.apply(j).title()).reversed())
                .thenComparing(Comparator.comparingInt((JobSnapshot j)->matched.apply(j).skills()).reversed())
                .thenComparing(Comparator.comparingInt((JobSnapshot j)->matched.apply(j).matched()).reversed())
                .thenComparing(Comparator.comparingInt((JobSnapshot j)->matched.apply(j).literalScore()).reversed())
                .thenComparing(Comparator.comparingDouble((JobSnapshot j)->fusion.getOrDefault(j.id(),0d)).reversed())
                .thenComparing(JobSnapshot::publishedAt,Comparator.nullsLast(Comparator.reverseOrder())).thenComparing(JobSnapshot::id);
    }
    public boolean matches(JobSnapshot j,Filters f,BigDecimal above,Instant now){
        if(!j.isPublic(now)||f.categoryId()!=null&&!f.categoryId().equals(j.categoryId())
                ||f.companyId()!=null&&!f.companyId().equals(j.company().id())
                ||present(f.location())&&!JobiText.fold(Objects.toString(j.location(),"")).contains(JobiText.fold(f.location()))
                ||f.employmentType()!=null&&!f.employmentType().equals(j.employmentType())
                ||f.workplaceType()!=null&&!f.workplaceType().equals(j.workplaceType())
                ||f.currency()!=null&&!f.currency().equalsIgnoreCase(j.currency())
                ||f.salaryMin()!=null&&j.salaryMax()!=null&&j.salaryMax().compareTo(f.salaryMin())<0
                ||f.salaryMax()!=null&&j.salaryMin()!=null&&j.salaryMin().compareTo(f.salaryMax())>0
                ||above!=null&&(j.salaryMax()==null||j.salaryMax().compareTo(above)<=0))return false;
        if(f.skillIds()!=null&&!f.skillIds().isEmpty()&&j.skills().stream().noneMatch(s->f.skillIds().contains(s.id())))return false;
        if(present(f.q()))for(String term:JobiSearchTerms.words(f.q())){
            if(JobiSearchTerms.alternatives(term).stream().noneMatch(a->contains(j.title(),a)||contains(j.description(),a)||contains(j.requirements(),a)))return false;
        }
        return true;
    }
    public static boolean anchored(Filters f){
        return present(f.q())||present(f.location())||f.categoryId()!=null||f.companyId()!=null||f.employmentType()!=null
                ||f.workplaceType()!=null||f.salaryMin()!=null||f.salaryMax()!=null||f.currency()!=null||f.skillIds()!=null&&!f.skillIds().isEmpty();
    }
    static boolean relevant(Evidence evidence){
        return evidence.requested()==0||evidence.title()>0||evidence.skills()>0||evidence.requirements()>0;
    }
    static List<String> terms(List<String> words){
        return words==null?List.of():words.stream().filter(Objects::nonNull).map(String::strip).filter(JobiSearchRanker::present).distinct().limit(8).toList();
    }
    static boolean contains(String text,String term){
        if(!present(term))return false;
        String value=JobiText.fold(Objects.toString(text,"")).replaceAll("\\s+"," ");String word=JobiText.fold(term).replaceAll("\\s+"," ");
        if(word.isBlank())return false;
        String start=Character.isLetterOrDigit(word.codePointAt(0))?"(?<![\\p{L}\\p{N}_])":"";
        String end=Character.isLetterOrDigit(word.codePointBefore(word.length()))?"(?![\\p{L}\\p{N}_])":"";
        return Pattern.compile(start+Pattern.quote(word)+end).matcher(value).find();
    }
    private static boolean present(String s){return s!=null&&!s.isBlank();}
}
