package com.caotung.judge.modules.contest.repository;

import com.caotung.judge.modules.contest.entity.Contestant;
import com.caotung.judge.modules.contest.entity.ContestantProblemResult;
import com.caotung.judge.modules.problems.entity.Problem;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ContestantProblemResultRepository extends JpaRepository<ContestantProblemResult, UUID> {
    Optional<ContestantProblemResult> findByContestantAndProblem(Contestant contestant, Problem problem);

    @EntityGraph(attributePaths = {"contestant.user", "problem"})
    List<ContestantProblemResult> findByContestantContestId(UUID contestId);
}
