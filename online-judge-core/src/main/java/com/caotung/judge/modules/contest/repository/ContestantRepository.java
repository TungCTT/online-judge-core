package com.caotung.judge.modules.contest.repository;

import com.caotung.judge.modules.contest.entity.Contest;
import com.caotung.judge.modules.contest.entity.Contestant;
import com.caotung.judge.modules.user.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ContestantRepository extends JpaRepository<Contestant, Integer> {
    boolean existsByContestAndUser(Contest contest, User user);
    Optional<Contestant> findByContestAndUser(Contest contest, User user);
    int countByContest(Contest contest);
    List<Contestant> findByContest(Contest contest);
}
