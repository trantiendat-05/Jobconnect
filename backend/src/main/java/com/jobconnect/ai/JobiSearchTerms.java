package com.jobconnect.ai;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/** Text/label normalization only. Experience words remain text searches, never new business enums or columns. */
public final class JobiSearchTerms {
    private JobiSearchTerms() { }
    private static String key(String value){return JobiText.fold(value).replaceAll("[^a-z0-9]","");}
    /** Position words stay mandatory searchable text when no matching catalog Skill exists. */
    public static String positionKeyword(String value){
        return switch(key(value)){case "backend"->"Backend";case "frontend"->"Frontend";case "fullstack"->"Fullstack";default->null;};
    }
    public static String experience(String value){
        return switch(key(value)){
            case "intern","internship","thuctap","thuctapsinh" -> "Intern";
            case "fresher","entrylevel","moiratruong","moitotnghiep" -> "Fresher";
            case "junior" -> "Junior"; case "senior" -> "Senior";
            case "middle","midlevel" -> "Middle"; case "lead" -> "Lead";
            default -> null;
        };
    }
    public static String employment(String value){
        if(value==null||value.isBlank()||experience(value)!=null)return null;
        return switch(key(value)){case "fulltime","toanthoigian"->"FULL_TIME";case "parttime","banthoigian"->"PART_TIME";case "contract","hopdong"->"CONTRACT";default->value.strip();};
    }
    public static String workplace(String value){
        if(value==null||value.isBlank())return null;
        return switch(key(value)){case "onsite","taivanphong"->"ONSITE";case "remote","lamtuxa","workfromhome","wfh"->"REMOTE";case "hybrid","kethop"->"HYBRID";default->value.strip();};
    }
    public static String requireExperience(String query,String experience){
        if(experience==null)return query;
        if(query==null||query.isBlank())return experience;
        return Pattern.compile("(?<![a-z0-9])"+Pattern.quote(JobiText.fold(experience))+"(?![a-z0-9])").matcher(JobiText.fold(query)).find()?query:query.strip()+" "+experience;
    }
    public static List<String> words(String query){
        var phrase=Pattern.compile("(?iu)(?:không yêu cầu kinh nghiệm|không cần kinh nghiệm|chưa có kinh nghiệm)");
        var match=phrase.matcher(query);
        if(match.find()){
            var result=new java.util.ArrayList<>(words(phrase.matcher(query).replaceAll(" ").strip()));
            result.add("không yêu cầu kinh nghiệm");return List.copyOf(result);
        }
        if(query.isBlank())return List.of();
        var words=Arrays.stream(query.strip().split("\\s+")).filter(word->word.matches(".*[\\p{L}\\p{N}].*")).distinct().toList();
        return words.isEmpty()?List.of(query.strip()):words;
    }
    public static List<String> alternatives(String word){
        if(key(word).equals("khongyeucaukinhnghiem"))
            return List.of("không yêu cầu kinh nghiệm","không cần kinh nghiệm","chưa có kinh nghiệm","mới tốt nghiệp","mới ra trường","Fresher","Intern","thực tập");
        return switch(key(word)){case "intern","internship"->List.of("Intern","thực tập");case "fresher"->List.of("Fresher","mới ra trường","mới tốt nghiệp");default->List.of(word);};
    }
    public static String withoutExperience(String q){
        return q==null?null:q.replaceAll("(?iu)(?<![\\p{L}\\p{N}])(?:không yêu cầu kinh nghiệm|không cần kinh nghiệm|chưa có kinh nghiệm|mới ra trường|mới tốt nghiệp|thực tập sinh|thực tập|internship|intern|fresher|entry[ -]?level|junior|middle|senior|lead)(?![\\p{L}\\p{N}])"," ").replaceAll("\\s+"," ").strip();
    }
}
