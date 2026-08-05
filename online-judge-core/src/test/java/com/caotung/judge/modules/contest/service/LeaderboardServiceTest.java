package com.caotung.judge.modules.contest.service;

import com.caotung.judge.modules.contest.dto.ContestLeaderboardResponse;
import com.caotung.judge.modules.contest.entity.Contest;
import com.caotung.judge.modules.contest.entity.ContestProblem;
import com.caotung.judge.modules.contest.entity.Contestant;
import com.caotung.judge.modules.contest.entity.ContestantProblemResult;
import com.caotung.judge.modules.contest.repository.ContestRepository;
import com.caotung.judge.modules.contest.repository.ContestantProblemResultRepository;
import com.caotung.judge.modules.contest.repository.ContestantRepository;
import com.caotung.judge.modules.problems.entity.Problem;
import com.caotung.judge.modules.submissions.repository.SubmissionRepository;
import com.caotung.judge.modules.user.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LeaderboardServiceTest {
    @Mock
    private ContestRepository contestRepository;

    @Mock
    private ContestantRepository contestantRepository;

    @Mock
    private ContestantProblemResultRepository resultRepository;

    @Mock
    private SubmissionRepository submissionRepository;

    @Mock
    private SimpMessagingTemplate messagingTemplate;

    private LeaderboardService leaderboardService;
    private Contest contest;
    private Problem firstProblem;
    private Problem secondProblem;
    private Contestant alice;
    private Contestant bob;
    private Contestant charlie;

    @BeforeEach
    void setUp() {
        leaderboardService = new LeaderboardService(
                contestRepository,
                contestantRepository,
                resultRepository,
                submissionRepository,
                messagingTemplate
        );

        contest = Contest.builder()
                .name("Weekly Contest")
                .build();
        contest.setId(UUID.randomUUID());

        firstProblem = problem("A", "a");
        secondProblem = problem("B", "b");
        contest.setContestProblems(List.of(
                contestProblem(firstProblem, 1),
                contestProblem(secondProblem, 2)
        ));

        alice = contestant(1, "alice");
        bob = contestant(2, "bob");
        charlie = contestant(3, "charlie");
    }

    @Test
    void ranksBySolvedCountFailedAttemptsThenLatestAcceptedTime() {
        Instant early = Instant.parse("2026-07-23T10:00:00Z");
        Instant late = Instant.parse("2026-07-23T10:05:00Z");

        when(contestRepository.findByIdWithProblems(contest.getId())).thenReturn(Optional.of(contest));
        when(contestantRepository.findByContest(contest)).thenReturn(List.of(alice, bob, charlie));
        when(resultRepository.findByContestantContestId(contest.getId())).thenReturn(List.of(
                pass(alice, firstProblem, 1, late),
                pass(alice, secondProblem, 0, late),
                pass(bob, firstProblem, 0, early),
                pass(bob, secondProblem, 0, early),
                pass(charlie, firstProblem, 0, early)
        ));

        ContestLeaderboardResponse leaderboard = leaderboardService.getLeaderboard(contest.getId());

        assertThat(leaderboard.getRows())
                .extracting(ContestLeaderboardResponse.Row::getUsername)
                .containsExactly("bob", "alice", "charlie");
        assertThat(leaderboard.getRows())
                .extracting(ContestLeaderboardResponse.Row::getRank)
                .containsExactly(1, 2, 3);
        assertThat(leaderboard.getRows().getFirst().getSolvedCount()).isEqualTo(2);
        assertThat(leaderboard.getRows().getFirst().getTotalFailedAttempts()).isZero();
    }

    private ContestProblem contestProblem(Problem problem, int orderIndex) {
        return ContestProblem.builder()
                .contest(contest)
                .problem(problem)
                .orderIndex(orderIndex)
                .build();
    }

    private ContestantProblemResult pass(
            Contestant contestant,
            Problem problem,
            int failedAttempts,
            Instant acceptedAt
    ) {
        return ContestantProblemResult.builder()
                .contestant(contestant)
                .problem(problem)
                .solved(true)
                .failedAttempts(failedAttempts)
                .acceptedAt(acceptedAt)
                .cellStatus(ContestantProblemResult.CellStatus.PASS)
                .build();
    }

    private Contestant contestant(int id, String username) {
        Contestant contestant = Contestant.builder()
                .contest(contest)
                .user(user(username))
                .position(id)
                .build();
        contestant.setId(id);
        return contestant;
    }

    private User user(String username) {
        User user = User.builder()
                .username(username)
                .password("encoded-password")
                .email(username + "@example.com")
                .role(User.Role.MEMBER)
                .isActive(true)
                .build();
        user.setId(UUID.randomUUID());
        return user;
    }

    private Problem problem(String title, String slug) {
        Problem problem = Problem.builder()
                .title(title)
                .slug(slug)
                .build();
        problem.setId(UUID.randomUUID());
        return problem;
    }
}
