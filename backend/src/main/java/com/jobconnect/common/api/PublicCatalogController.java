package com.jobconnect.common.api;
import com.jobconnect.category.service.CategoryService;
import com.jobconnect.skill.service.SkillService;
import com.jobconnect.company.CompanyRepository;
import com.jobconnect.company.Company;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
@RestController
@RequestMapping("/api/v1")
public class PublicCatalogController {
 private final CategoryService categories; private final SkillService skills; private final CompanyRepository companies;
 public PublicCatalogController(CategoryService c,SkillService s,CompanyRepository co){categories=c;skills=s;companies=co;}
 public record Catalog(java.util.UUID id,String name,String description,boolean active){}
 public record CompanyItem(UUID id,String name,String description,String website,String industry,String size,String address,String logoUrl) { static CompanyItem from(Company c){return new CompanyItem(c.getId(),c.getName(),c.getDescription(),c.getWebsite(),c.getIndustry(),c.getSize(),c.getAddress(),c.getLogoUrl());}}
 @GetMapping("/categories") public List<Catalog> categories(){return categories.listActive().stream().map(c->new Catalog(c.getId(),c.getName(),c.getDescription(),true)).toList();}
 @GetMapping("/skills") public List<Catalog> skills(@RequestParam(defaultValue="") String q){return skills.listActive().stream().filter(s->s.getName().toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT))).map(s->new Catalog(s.getId(),s.getName(),s.getDescription(),true)).toList();}
 @GetMapping("/companies") @Transactional(readOnly=true) public PageResponse<CompanyItem> companies(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,@RequestParam(required=false) String sort){return PageResponse.from(companies.findAll(Paging.of(page,size,sort,"name,asc",Set.of("name","createdAt"))),CompanyItem::from);}
}