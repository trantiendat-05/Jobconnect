package com.jobconnect.skill;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface SkillRepository extends JpaRepository<Skill, UUID> {
    java.util.Optional<Skill> findByNameIgnoreCase(String name);
    java.util.List<Skill> findByActiveTrueOrderByNameAsc();
    java.util.List<Skill> findByIdInAndActiveTrue(java.util.Collection<java.util.UUID> ids);
}
