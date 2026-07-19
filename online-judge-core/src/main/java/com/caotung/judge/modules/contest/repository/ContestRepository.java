package com.caotung.judge.modules.contest.repository;

import com.caotung.judge.common.enums.ContestStatus;
import com.caotung.judge.modules.contest.entity.Contest;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface ContestRepository extends JpaRepository<Contest, UUID> {
    @EntityGraph(attributePaths = "contestProblems.problem")
    @Query("select c from Contest c where c.id = :id")
    Optional<Contest> findByIdWithProblems(@Param("id") UUID id);

    @Modifying
    @Query("""
        UPDATE Contest c
        set c.currentCount = c.currentCount +1
        where c.contestCode = :contestCode
        and c.currentCount < c.participants
""")
    int tryReserveSlot(@Param("contestCode") String contestCode);

    Contest findByContestCode(String contestCode);

    @Modifying
    @Query("""
        UPDATE Contest c
        set c.status = :activeStatus
        where c.status = :inactiveStatus
        and c.startTime is not null
        and c.startTime <= :now
        and (c.endTime is null or c.endTime > :now)
""")
    int activateDueContests(
            @Param("now") Instant now,
            @Param("inactiveStatus") ContestStatus inactiveStatus,
            @Param("activeStatus") ContestStatus activeStatus
    );

    @Modifying
    @Query("""
        UPDATE Contest c
        set c.status = :completedStatus
        where c.status = :activeStatus
        and c.endTime is not null
        and c.endTime <= :now
""")
    int completeEndedContests(
            @Param("now") Instant now,
            @Param("activeStatus") ContestStatus activeStatus,
            @Param("completedStatus") ContestStatus completedStatus
    );
}
