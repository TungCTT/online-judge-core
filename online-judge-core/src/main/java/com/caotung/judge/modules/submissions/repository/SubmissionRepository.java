package com.caotung.judge.modules.submissions.repository;

import com.caotung.judge.modules.submissions.entity.Submission;
import com.caotung.judge.modules.contest.entity.Contest;
import com.caotung.judge.modules.problems.entity.Problem;
import com.caotung.judge.modules.user.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface SubmissionRepository extends JpaRepository<Submission, UUID> {
    List<Submission> findByUserOrderByCreatedAtDesc(User user);
    List<Submission> findByContestAndUserAndProblemOrderByCreatedAtAsc(Contest contest, User user, Problem problem);
}
