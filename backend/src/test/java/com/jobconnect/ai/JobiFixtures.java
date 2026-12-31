package com.jobconnect.ai;

import com.jobconnect.ai.JobiDtos.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

final class JobiFixtures {
    static final Instant NOW=Instant.parse("2026-12-27T12:00:00Z");
    static final UUID JOB=UUID.fromString("00000000-0000-0000-0000-000000000051");
    static JobSnapshot job(String status,Instant expiry,String title,String description){
        return new JobSnapshot(JOB,title,description,"Java và kiểm thử","Đào tạo", "FULL_TIME","HYBRID","Hà Nội",null,null,"VND",status,NOW.minusSeconds(1000),expiry,
                new Company(UUID.fromString("00000000-0000-0000-0000-000000000061"),"Công ty kiểm thử cô lập","Phần mềm",null,"CNTT","20", "Hà Nội",null),
                UUID.fromString("00000000-0000-0000-0000-000000000071"),"IT","Phần mềm",List.of(new Skill(UUID.fromString("00000000-0000-0000-0000-000000000081"),"Java","Lập trình",true)));
    }
    static JobSnapshot open(){return job("OPEN",NOW.plusSeconds(86400),"Lập trình viên Java","Phát triển phần mềm Java");}
    static JobSnapshot withId(JobSnapshot j,UUID id){return new JobSnapshot(id,j.title(),j.description(),j.requirements(),j.benefits(),j.employmentType(),j.workplaceType(),j.location(),j.salaryMin(),j.salaryMax(),j.currency(),j.status(),j.publishedAt(),j.expiresAt(),j.company(),j.categoryId(),j.categoryName(),j.categoryDescription(),j.skills());}
}
