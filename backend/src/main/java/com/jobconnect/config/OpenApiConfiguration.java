package com.jobconnect.config;

import io.swagger.v3.oas.models.*;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.*;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.media.*;
import org.springdoc.core.customizers.*;
import org.springframework.context.annotation.*;
import java.util.*;

@Configuration
public class OpenApiConfiguration {
 @Bean public OpenAPI jobConnectOpenAPI(){return new OpenAPI().info(new Info().title("JobConnect REST API").version("1.0").description("Recruitment platform. Access tokens use Bearer authentication. Ownership and account token_version are checked by the server. Page numbers start at zero. Email delivery is outside the localhost demo scope.")).components(new Components().addSecuritySchemes("bearerAuth",new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")));}
 @Bean public OpenApiCustomizer documentContracts(){return api->{api.getPaths().forEach((path,item)->item.readOperationsMap().forEach((method,operation)->{
  if(!path.startsWith("/api/v1/"))return;
  String module=path.substring("/api/v1/".length()).split("/")[0];String tag=switch(module){case "ai"->"Jobi AI";case "auth"->"Authentication";case "candidates"->path.contains("resumes")?"Resumes":path.contains("applications")?"Applications":path.contains("saved-jobs")?"Saved Jobs":"Candidate";case "employers"->path.contains("applications")?"Applications":path.contains("jobs")?"Jobs":path.contains("company")?"Companies":"Employer";case "admin"->"Admin";case "users"->"Account";default->Character.toUpperCase(module.charAt(0))+module.substring(1);};operation.setTags(List.of(tag));
  boolean publicApi=method==PathItem.HttpMethod.GET&&(module.equals("jobs")||module.equals("companies")||module.equals("categories")||module.equals("skills"))||path.matches(".*/auth/(login|refresh|register/.*)");
  operation.setSecurity(publicApi?List.of():List.of(new SecurityRequirement().addList("bearerAuth")));
  if(operation.getSummary()==null)operation.setSummary(method+" "+path.replace("/api/v1/",""));
  operation.setDescription((publicApi?"Public endpoint. ":"Requires an active authenticated account. ")+(module.equals("admin")?"ADMIN only. ":module.equals("candidates")?"CANDIDATE only; data scoped to authenticated candidate. ":module.equals("employers")?"EMPLOYER only; company/job/application ownership is checked. ":"")+"UUID identifiers; ISO-8601 timestamps. Optional page/size parameters return a page when provided on legacy list endpoints. Job states: OPEN, CLOSED, HIDDEN. Application states: PENDING, REVIEWING, ACCEPTED, REJECTED, WITHDRAWN; terminal states cannot transition.");
  Map<String,String> errors=new LinkedHashMap<>();errors.put("400","Invalid input");if(!publicApi){errors.put("401","Missing, expired or invalid token; inactive account or token_version mismatch");errors.put("403","Role or ownership denied");}errors.put("404","Resource missing or ownership hidden");if(method!=PathItem.HttpMethod.GET)errors.put("409","Duplicate data, referenced resume or invalid state transition");errors.put("500","Unexpected server error");if(path.contains("resumes")||path.endsWith("/resume"))errors.put("503","Private storage unavailable");
  if(module.equals("ai")){operation.setDescription("CANDIDATE only. Current account is_active/token_version and conversation ownership are checked. Vietnamese career assistant; real public OPEN/unexpired jobs only. Daily question and provider Free Tier limits apply. History expires after 30 days. No automatic application or CV-file analysis.");errors.put("429","Candidate or provider Free Tier limit; Retry-After header");errors.put("502","Provider output failed schema/grounding validation");errors.put("503","Gemini unavailable and no safe factual fallback");errors.put("504","Request deadline exceeded");}
  errors.forEach((code,description)->operation.getResponses().addApiResponse(code,new ApiResponse().description(description).content(new Content().addMediaType("application/json",new MediaType().schema(new ObjectSchema().addProperty("code",new StringSchema()).addProperty("message",new StringSchema()).addProperty("fieldErrors",new ArraySchema().items(new ObjectSchema())).addProperty("timestamp",new StringSchema().format("date-time")).addProperty("path",new StringSchema()))))));
  if(method==PathItem.HttpMethod.GET){
   String responseType=null;
   if(path.equals("/api/v1/candidates/me/resumes"))responseType="com.jobconnect.resume.ResumeController$ResumeResponse";
   else if(path.equals("/api/v1/candidates/me/saved-jobs"))responseType="com.jobconnect.savedjob.SavedJobController$SavedJobResponse";
   else if(path.equals("/api/v1/notifications"))responseType="com.jobconnect.notification.NotificationController$NotificationResponse";
   else if(path.equals("/api/v1/candidates/me/applications")||path.equals("/api/v1/employers/me/jobs/{jobId}/applications"))responseType="com.jobconnect.application.ApplicationController$ApplicationResponse";
   if(responseType!=null){try{var resolved=io.swagger.v3.core.converter.ModelConverters.getInstance().resolveAsResolvedSchema(new io.swagger.v3.core.converter.AnnotatedType(Class.forName(responseType)).resolveAsRef(true));resolved.referencedSchemas.forEach(api.getComponents()::addSchemas);var list=new ArraySchema().items(resolved.schema);var page=new ObjectSchema().addProperty("content",list).addProperty("page",new IntegerSchema().minimum(java.math.BigDecimal.ZERO)).addProperty("size",new IntegerSchema()).addProperty("totalElements",new IntegerSchema().format("int64")).addProperty("totalPages",new IntegerSchema());operation.getResponses().addApiResponse("200",new ApiResponse().description("Owned records; array without page, paged response when page is supplied").content(new Content().addMediaType("application/json",new MediaType().schema(new ComposedSchema().addOneOfItem(list).addOneOfItem(page)))));}catch(ClassNotFoundException exception){throw new IllegalStateException("Missing documented response type",exception);}}
  }
  if(path.contains("/auth/register/")){var success=operation.getResponses().remove("200");operation.getResponses().addApiResponse("201",success==null?new ApiResponse().description("Account and role-specific profile created"):success.description("Account and role-specific profile created"));}
  if(path.endsWith("/auth/logout")||path.endsWith("/users/me/password")){operation.getResponses().remove("200");operation.getResponses().addApiResponse("204",new ApiResponse().description("Completed; no response body"));}
  if(path.endsWith("/download")||path.endsWith("/resume"))operation.getResponses().addApiResponse("200",new ApiResponse().description("Authorized private CV download").content(new Content().addMediaType("application/octet-stream",new MediaType().schema(new StringSchema().format("binary")))));
  if(method==PathItem.HttpMethod.DELETE&&path.contains("resumes"))operation.getResponses().addApiResponse("202",new ApiResponse().description("Metadata removed; storage cleanup pending reconciliation"));
 }));};}
}
