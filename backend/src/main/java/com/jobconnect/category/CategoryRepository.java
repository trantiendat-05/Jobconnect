package com.jobconnect.category;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface CategoryRepository extends JpaRepository<Category, UUID> {
    java.util.Optional<Category> findByNameIgnoreCase(String name);
    java.util.List<Category> findByActiveTrueOrderByNameAsc();
}
