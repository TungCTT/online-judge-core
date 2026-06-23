package com.caotung.judge.modules.contest.repository;

import com.caotung.judge.modules.contest.entity.Contest;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface ContestRepository extends JpaRepository<Contest, UUID> {
    @EntityGraph(attributePaths = "contestProblems.problem")
    @Query("select c from Contest c where c.id = :id")
    Optional<Contest> findByIdWithProblems(@Param("id") UUID id);
}
