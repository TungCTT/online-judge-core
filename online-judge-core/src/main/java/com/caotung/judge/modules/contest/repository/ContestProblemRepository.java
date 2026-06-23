package com.caotung.judge.modules.contest.repository;

import com.caotung.judge.modules.contest.entity.ContestProblem;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ContestProblemRepository extends JpaRepository<ContestProblem, Long> {
}
