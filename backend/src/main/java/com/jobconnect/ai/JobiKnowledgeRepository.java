package com.jobconnect.ai;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobconnect.ai.JobiDtos.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.*;

@Repository
@ConditionalOnProperty(prefix="jobconnect.ai",name="enabled",havingValue="true")
public class JobiKnowledgeRepository {
    public record CatalogTerm(UUID id,String kind,String name) { }
    public List<CatalogTerm> catalogTerms(){return sql.query("SELECT id,'skill' AS kind,name FROM public.skills UNION ALL SELECT id,'category' AS kind,name FROM public.categories UNION ALL SELECT NULL::uuid,'location',location FROM public.jobs WHERE status='OPEN' AND expires_at>now() AND location IS NOT NULL GROUP BY location",Map.of(),(r,n)->new CatalogTerm(r.getObject(1,UUID.class),r.getString(2),r.getString(3)));}
    private final NamedParameterJdbcTemplate sql;private final ObjectMapper json;
    private volatile String vectorSchema;
    public List<CatalogTerm> criterionNames(Collection<UUID> skillIds,Collection<UUID> categoryIds){
        var parts=new ArrayList<String>();var p=new HashMap<String,Object>();
        if(!skillIds.isEmpty()){parts.add("SELECT id,'skill' AS kind,name FROM public.skills WHERE id IN (:skills)");p.put("skills",skillIds);}
        if(!categoryIds.isEmpty()){parts.add("SELECT id,'category' AS kind,name FROM public.categories WHERE id IN (:categories)");p.put("categories",categoryIds);}
        if(parts.isEmpty())return List.of();
        return sql.query(String.join(" UNION ALL ",parts),p,(r,n)->new CatalogTerm(r.getObject(1,UUID.class),r.getString(2),r.getString(3)));
    }
    public JobiKnowledgeRepository(NamedParameterJdbcTemplate sql,ObjectMapper json){this.sql=sql;this.json=json;}
    private static final String SOURCE="""
        SELECT j.*,c.name AS company_name,c.description AS company_description,c.website,c.industry,c.size,c.address,c.logo_url,
        cat.name AS category_name,cat.description AS category_description,
        COALESCE((SELECT jsonb_agg(jsonb_build_object('id',s.id,'name',s.name,'description',s.description,'active',s.is_active) ORDER BY s.id)
          FROM public.job_skills js JOIN public.skills s ON s.id=js.skill_id WHERE js.job_id=j.id),'[]'::jsonb)::text AS skill_json
        FROM public.jobs j JOIN public.companies c ON c.id=j.company_id JOIN public.categories cat ON cat.id=j.category_id
        """;
    public List<JobSnapshot> load(Collection<UUID> ids){if(ids.isEmpty())return List.of();return sql.query(SOURCE+" WHERE j.id IN (:ids)",Map.of("ids",ids),this::map);}
    public Optional<JobSnapshot> load(UUID id){return load(List.of(id)).stream().findFirst();}
    public List<UUID> allJobIds(){return sql.queryForList("SELECT id FROM public.jobs ORDER BY id",Map.of(),UUID.class);}
    public List<UUID> companyJobIds(UUID id){return sql.queryForList("SELECT id FROM public.jobs WHERE company_id=:id",Map.of("id",id),UUID.class);}
    public List<UUID> categoryJobIds(UUID id){return sql.queryForList("SELECT id FROM public.jobs WHERE category_id=:id",Map.of("id",id),UUID.class);}
    public List<UUID> skillJobIds(UUID id){return sql.queryForList("SELECT job_id FROM public.job_skills WHERE skill_id=:id",Map.of("id",id),UUID.class);}
    public Optional<Company> company(UUID id){return sql.query("SELECT * FROM public.companies WHERE id=:id",Map.of("id",id),(r,n)->new Company(id,r.getString("name"),r.getString("description"),r.getString("website"),r.getString("industry"),r.getString("size"),r.getString("address"),r.getString("logo_url"))).stream().findFirst();}
    public Map<UUID,Company> companies(Collection<UUID> ids){
        if(ids.isEmpty())return Map.of();Map<UUID,Company> result=new HashMap<>();
        sql.query("SELECT id,name,description,website,industry,size,address,logo_url FROM public.companies WHERE id IN(:ids)",Map.of("ids",ids),r->{UUID id=r.getObject("id",UUID.class);result.put(id,new Company(id,r.getString("name"),r.getString("description"),r.getString("website"),r.getString("industry"),r.getString("size"),r.getString("address"),r.getString("logo_url")));});return result;
    }
    public Optional<UUID> uniqueCompany(String name){
        var ids=sql.queryForList("SELECT id FROM public.companies WHERE lower(name)=lower(:name) LIMIT 2",Map.of("name",name),UUID.class);
        return ids.size()==1?Optional.of(ids.get(0)):Optional.empty();
    }
    public Optional<UUID> resolveName(String table,String name){
        if(name==null||name.isBlank())return Optional.empty();
        if(!Set.of("companies","categories","skills").contains(table))throw new IllegalArgumentException("Unknown catalog");
        var exact=sql.queryForList("SELECT id FROM public."+table+" WHERE lower(name)=lower(:name) ORDER BY id LIMIT 1",Map.of("name",name.trim()),UUID.class).stream().findFirst();
        if(exact.isPresent())return exact;
        String folded=JobiText.fold(name.trim());
        var matches=sql.query("SELECT id,name FROM public."+table+" ORDER BY id LIMIT 300",Map.of(),(r,n)->Map.entry(r.getObject(1,UUID.class),r.getString(2))).stream()
                .filter(e->JobiText.fold(e.getValue()).contains(folded)).toList();
        return matches.size()==1?Optional.of(matches.get(0).getKey()):Optional.empty();
    }
    public ProfileContext profile(UUID candidate){
        var names=sql.queryForList("SELECT s.name FROM public.candidate_skills cs JOIN public.skills s ON s.id=cs.skill_id WHERE cs.candidate_id=:id ORDER BY s.name",Map.of("id",candidate),String.class);
        String location=sql.queryForObject("SELECT location FROM public.candidate_profiles WHERE id=:id",Map.of("id",candidate),String.class);
        String region=JobiText.clean(location);if(region.length()>60||region.matches(".*\\d.*"))region="";
        return new ProfileContext(names.stream().map(JobiText::clean).toList(),region);
    }
    public String vectorSchema(){
        if(vectorSchema==null){String name=sql.queryForObject("SELECT n.nspname FROM pg_extension e JOIN pg_namespace n ON n.oid=e.extnamespace WHERE e.extname='vector'",Map.of(),String.class);if(name==null||!name.matches("[a-zA-Z_][a-zA-Z0-9_]*"))throw new IllegalStateException("pgvector schema unavailable");vectorSchema="\""+name+"\"";}
        return vectorSchema;
    }
    public List<UUID> semantic(float[] vector,Filters filters,String version,int limit,Instant now){
        return semantic(vector,filters,version,limit,now,null);
    }
    public List<UUID> semantic(float[] vector,Filters filters,String version,int limit,Instant now,java.math.BigDecimal salaryAbove){
        var params=params(filters,now);params.put("embedding",vectorLiteral(vector));params.put("version",version);params.put("limit",limit);
        String extension=vectorSchema();
        return sql.queryForList("SELECT j.id FROM public.jobs j JOIN jobi_ai.ai_job_chunks v ON v.job_id=j.id WHERE v.index_version=:version AND "+where(filters,params)+above(salaryAbove,params)
                +" GROUP BY j.id ORDER BY min(v.embedding OPERATOR("+extension+".<=>) CAST(:embedding AS "+extension+".vector)),j.id LIMIT :limit",params,UUID.class);
    }
    public List<UUID> lexical(Filters filters,List<String> keywords,int limit,Instant now){
        return lexical(filters,keywords,limit,now,null);
    }
    public List<UUID> lexical(Filters filters,List<String> keywords,int limit,Instant now,java.math.BigDecimal salaryAbove){
        var params=params(filters,now);params.put("limit",limit);var extra=new ArrayList<String>();
        var scores=new ArrayList<String>();var titles=new ArrayList<String>();var skillScores=new ArrayList<String>();
        for(String keyword:JobiSearchRanker.terms(keywords)){
            String key="word"+extra.size();params.put(key,wordPattern(keyword));
            String title=folded("j.title")+" ~ :"+key,requirements=folded("j.requirements")+" ~ :"+key,description=folded("j.description")+" ~ :"+key;
            String skill="EXISTS(SELECT 1 FROM public.job_skills js JOIN public.skills s ON s.id=js.skill_id WHERE js.job_id=j.id AND "+folded("s.name")+" ~ :"+key+")";
            extra.add("("+title+" OR "+requirements+" OR "+description+" OR "+skill+")");
            titles.add("CASE WHEN "+title+" THEN 1 ELSE 0 END");
            skillScores.add("CASE WHEN "+skill+" THEN 1 ELSE 0 END");
            scores.add("(CASE WHEN "+title+" THEN 8 ELSE 0 END+CASE WHEN "+skill+" THEN 6 ELSE 0 END+CASE WHEN "+requirements+" THEN 3 ELSE 0 END+CASE WHEN "+description+" THEN 1 ELSE 0 END)");
        }
        String score=scores.isEmpty()?"":"("+String.join("+",titles)+") DESC,("+String.join("+",skillScores)+") DESC,("+String.join("+",scores)+") DESC,";
        return sql.queryForList("SELECT j.id FROM public.jobs j WHERE "+where(filters,params)+above(salaryAbove,params)+(extra.isEmpty()?"":" AND ("+String.join(" OR ",extra)+")")+" ORDER BY "+score+"j.published_at DESC,j.id LIMIT :limit",params,UUID.class);
    }
    public List<com.jobconnect.ai.JobiQueryPlanner.Field> relaxations(Map<com.jobconnect.ai.JobiQueryPlanner.Field,Filters> choices,java.math.BigDecimal salaryAbove,Instant now){
        if(choices.isEmpty())return List.of();
        if(choices.size()>4)throw new IllegalArgumentException("Diagnostic query budget exceeded");
        var statements=new ArrayList<String>();var parameters=new HashMap<String,Object>();int index=0;
        for(var entry:choices.entrySet()){
            String prefix="d"+index++ +"_";var local=params(entry.getValue(),now);
            String predicate=where(entry.getValue(),local)+above(entry.getKey()==com.jobconnect.ai.JobiQueryPlanner.Field.SALARY?null:salaryAbove,local);
            var matcher=java.util.regex.Pattern.compile(":([A-Za-z][A-Za-z0-9_]*)").matcher(predicate);var output=new StringBuffer();
            while(matcher.find())matcher.appendReplacement(output,java.util.regex.Matcher.quoteReplacement(":"+prefix+matcher.group(1)));matcher.appendTail(output);
            local.forEach((name,value)->parameters.put(prefix+name,value));parameters.put(prefix+"label",entry.getKey().name());
            statements.add("SELECT CAST(:"+prefix+"label AS text) AS criterion WHERE EXISTS(SELECT 1 FROM public.jobs j WHERE "+output+")");
        }
        return sql.queryForList(String.join(" UNION ALL ",statements),parameters,String.class).stream().map(com.jobconnect.ai.JobiQueryPlanner.Field::valueOf).toList();
    }
    public record Coverage(long eligible,long indexed) { }
    public Coverage coverage(Filters filters,String version,java.math.BigDecimal salaryAbove,Instant now){
        var p=params(filters,now);p.put("version",version);
        return sql.queryForObject("SELECT count(*) AS eligible,count(*) FILTER(WHERE EXISTS(SELECT 1 FROM jobi_ai.ai_job_chunks v WHERE v.job_id=j.id AND v.index_version=:version)) AS indexed FROM public.jobs j WHERE "+where(filters,p)+above(salaryAbove,p),p,
                (r,n)->new Coverage(r.getLong("eligible"),r.getLong("indexed")));
    }
    private String above(java.math.BigDecimal amount,Map<String,Object> params){
        if(amount==null)return "";
        params.put("salaryAbove",amount);return " AND j.salary_max IS NOT NULL AND j.salary_max>:salaryAbove";
    }
    private Map<String,Object> params(Filters f,Instant now){return new HashMap<>(Map.of("now",java.sql.Timestamp.from(now)));}
    private String where(Filters f,Map<String,Object> p){
        var terms=new ArrayList<String>(List.of("j.status='OPEN'","j.expires_at>:now"));
        if(f.categoryId()!=null){terms.add("j.category_id=:category");p.put("category",f.categoryId());}
        if(f.companyId()!=null){terms.add("j.company_id=:company");p.put("company",f.companyId());}
        if(f.location()!=null&&!f.location().isBlank()){terms.add(folded("j.location")+" LIKE :location ESCAPE '\\'");p.put("location","%"+escapeLike(JobiText.fold(f.location()))+"%");}
        if(f.employmentType()!=null){terms.add("j.employment_type=:employment");p.put("employment",f.employmentType());}
        if(f.workplaceType()!=null){terms.add("j.workplace_type=:workplace");p.put("workplace",f.workplaceType());}
        if(f.salaryMin()!=null){terms.add("(j.salary_max IS NULL OR j.salary_max>=:min)");p.put("min",f.salaryMin());}
        if(f.salaryMax()!=null){terms.add("(j.salary_min IS NULL OR j.salary_min<=:max)");p.put("max",f.salaryMax());}
        if(f.currency()!=null){terms.add("upper(j.currency)=:currency");p.put("currency",f.currency().toUpperCase(Locale.ROOT));}
        if(f.skillIds()!=null&&!f.skillIds().isEmpty()){terms.add("EXISTS(SELECT 1 FROM public.job_skills js WHERE js.job_id=j.id AND js.skill_id IN (:skills))");p.put("skills",f.skillIds());}
        if(f.q()!=null&&!f.q().isBlank()){
            int index=0;
            for(String word:JobiSearchTerms.words(f.q())){
                var alternatives=new ArrayList<String>();
                for(String alternative:JobiSearchTerms.alternatives(word)){
                    String key="required"+index++;p.put(key,wordPattern(alternative));
                    alternatives.add("("+folded("j.title")+" ~ :"+key+" OR "+folded("j.description")+" ~ :"+key+" OR "+folded("j.requirements")+" ~ :"+key+")");
                }
                terms.add("("+String.join(" OR ",alternatives)+")");
            }
        }
        return String.join(" AND ",terms);
    }
    private static final String VIETNAMESE="àáảãạăằắẳẵặâầấẩẫậèéẻẽẹêềếểễệìíỉĩịòóỏõọôồốổỗộơờớởỡợùúủũụưừứửữựỳýỷỹỵđ";
    private static String folded(String column){return "translate(lower(COALESCE("+column+",'')), '"+VIETNAMESE+"', '"+JobiText.fold(VIETNAMESE)+"')";}
    private static String wordPattern(String value){
        String term=JobiText.fold(value.strip());var pattern=new StringBuilder();
        if(term.isBlank())return "a^";
        if(Character.isLetterOrDigit(term.codePointAt(0)))pattern.append("(^|[^[:alnum:]_])");
        for(char c:term.toCharArray()){
            if(Character.isWhitespace(c)){pattern.append("[[:space:]]+");continue;}
            if("\\.^$|?*+()[]{}".indexOf(c)>=0)pattern.append('\\');pattern.append(c);
        }
        if(Character.isLetterOrDigit(term.codePointBefore(term.length())))pattern.append("([^[:alnum:]_]|$)");
        return pattern.toString();
    }
    public static String vectorLiteral(float[] values){var text=new StringJoiner(",","[","]");for(float value:values){if(!Float.isFinite(value))throw new IllegalArgumentException("Non-finite embedding");text.add(Float.toString(value));}return text.toString();}
    private static String escapeLike(String s){return s.replace("\\","\\\\").replace("%","\\%").replace("_","\\_");}
    private JobSnapshot map(ResultSet r,int row)throws SQLException{
        List<Skill> skills;try{skills=json.readValue(r.getString("skill_json"),new TypeReference<List<Skill>>(){});}catch(Exception e){throw new SQLException("Invalid public skill projection");}
        return new JobSnapshot(r.getObject("id",UUID.class),r.getString("title"),r.getString("description"),r.getString("requirements"),r.getString("benefits"),r.getString("employment_type"),r.getString("workplace_type"),r.getString("location"),r.getBigDecimal("salary_min"),r.getBigDecimal("salary_max"),r.getString("currency"),r.getString("status"),r.getTimestamp("published_at").toInstant(),r.getTimestamp("expires_at").toInstant(),
            new Company(r.getObject("company_id",UUID.class),r.getString("company_name"),r.getString("company_description"),r.getString("website"),r.getString("industry"),r.getString("size"),r.getString("address"),r.getString("logo_url")),r.getObject("category_id",UUID.class),r.getString("category_name"),r.getString("category_description"),skills);
    }
}
