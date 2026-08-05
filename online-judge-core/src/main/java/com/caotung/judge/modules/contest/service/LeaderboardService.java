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
import com.caotung.judge.modules.submissions.entity.Submission;
import com.caotung.judge.modules.submissions.repository.SubmissionRepository;
import com.caotung.judge.modules.user.entity.User;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class LeaderboardService {
    private static final String LEADERBOARD_TOPIC = "/topic/contests/%s/leaderboard";

    private final ContestRepository contestRepository;
    private final ContestantRepository contestantRepository;
    private final ContestantProblemResultRepository resultRepository;
    private final SubmissionRepository submissionRepository;
    private final SimpMessagingTemplate messagingTemplate;

    @Transactional
    public ContestLeaderboardResponse getLeaderboard(UUID contestId) {
        Contest contest = contestRepository.findByIdWithProblems(contestId)
                .orElseThrow(() -> new RuntimeException("Contest not found: " + contestId));

        List<ContestProblem> contestProblems = orderedContestProblems(contest);
        List<Contestant> contestants = contestantRepository.findByContest(contest);
        List<ContestantProblemResult> results = resultRepository.findByContestantContestId(contestId);
        Map<String, ContestantProblemResult> resultsByContestantAndProblem = results.stream()
                .collect(Collectors.toMap(
                        result -> resultKey(result.getContestant().getId(), result.getProblem().getId()),
                        result -> result
                ));

        List<ContestLeaderboardResponse.Row> rows = contestants.stream()
                .map(contestant -> buildRow(contestant, contestProblems, resultsByContestantAndProblem))
                .sorted(leaderboardComparator())
                .toList();

        for (int i = 0; i < rows.size(); i++) {
            rows.get(i).setRank(i + 1);
        }

        return ContestLeaderboardResponse.builder()
                .contestId(contest.getId())
                .problems(contestProblems.stream()
                        .map(this::buildProblemHeader)
                        .toList())
                .rows(rows)
                .build();
    }

    @Transactional
    public void applySubmissionUpdate(Submission submission) {
        if (submission.getType() != Submission.SubmissionType.CONTEST
                || submission.getContest() == null
                || submission.getProblem() == null
                || submission.getUser() == null) {
            return;
        }

        Optional<Contestant> contestant = contestantRepository.findByContestAndUser(
                submission.getContest(),
                submission.getUser()
        );
        if (contestant.isEmpty()) {
            return;
        }

        ContestantProblemResult result = resultRepository
                .findByContestantAndProblem(contestant.get(), submission.getProblem())
                .orElseGet(() -> ContestantProblemResult.builder()
                        .contestant(contestant.get())
                        .problem(submission.getProblem())
                        .build());

        recomputeResult(result, submission);
        resultRepository.save(result);
        broadcastLeaderboard(submission.getContest().getId());
    }

    private void recomputeResult(ContestantProblemResult result, Submission triggeringSubmission) {
        List<Submission> submissions = submissionRepository.findByContestAndUserAndProblemOrderByCreatedAtAsc(
                triggeringSubmission.getContest(),
                triggeringSubmission.getUser(),
                triggeringSubmission.getProblem()
        );
        Optional<Submission> acceptedSubmission = submissions.stream()
                .filter(submission -> submission.getStatus() == Submission.SubmissionStatus.ACCEPTED)
                .findFirst();
        Instant acceptedAt = acceptedSubmission
                .map(this::eventTimeFor)
                .orElse(null);

        int failedAttempts = (int) submissions.stream()
                .filter(this::isFailedAttempt)
                .filter(submission -> acceptedAt == null || !eventTimeFor(submission).isAfter(acceptedAt))
                .count();

        Submission latestSubmission = submissions.isEmpty()
                ? triggeringSubmission
                : submissions.getLast();

        result.setSolved(acceptedSubmission.isPresent());
        result.setAcceptedAt(acceptedAt);
        result.setFailedAttempts(failedAttempts);
        result.setCellStatus(cellStatusFor(acceptedSubmission.isPresent(), latestSubmission.getStatus()));
        result.setLastSubmissionId(latestSubmission.getId());
    }

    private boolean isFailedAttempt(Submission submission) {
        return switch (submission.getStatus()) {
            case WRONG_ANSWER,
                 TIME_LIMIT_EXCEEDED,
                 MEMORY_LIMIT_EXCEEDED,
                 RUNTIME_ERROR,
                 COMPILE_ERROR -> true;
            case PENDING, JUDGING, ACCEPTED, SYSTEM_ERROR -> false;
        };
    }

    private ContestantProblemResult.CellStatus cellStatusFor(
            boolean solved,
            Submission.SubmissionStatus submissionStatus
    ) {
        if (solved) {
            return ContestantProblemResult.CellStatus.PASS;
        }

        return switch (submissionStatus) {
            case PENDING -> ContestantProblemResult.CellStatus.PENDING;
            case JUDGING -> ContestantProblemResult.CellStatus.JUDGING;
            case ACCEPTED -> ContestantProblemResult.CellStatus.PASS;
            case WRONG_ANSWER,
                 TIME_LIMIT_EXCEEDED,
                 MEMORY_LIMIT_EXCEEDED,
                 RUNTIME_ERROR,
                 COMPILE_ERROR,
                 SYSTEM_ERROR -> ContestantProblemResult.CellStatus.FAILED;
        };
    }

    private void broadcastLeaderboard(UUID contestId) {
        messagingTemplate.convertAndSend(
                LEADERBOARD_TOPIC.formatted(contestId),
                getLeaderboard(contestId)
        );
    }

    private ContestLeaderboardResponse.ProblemHeader buildProblemHeader(ContestProblem contestProblem) {
        Problem problem = contestProblem.getProblem();
        return ContestLeaderboardResponse.ProblemHeader.builder()
                .problemId(problem.getId())
                .title(problem.getTitle())
                .slug(problem.getSlug())
                .orderIndex(contestProblem.getOrderIndex())
                .build();
    }

    private ContestLeaderboardResponse.Row buildRow(
            Contestant contestant,
            List<ContestProblem> contestProblems,
            Map<String, ContestantProblemResult> resultsByContestantAndProblem
    ) {
        List<ContestLeaderboardResponse.Cell> cells = contestProblems.stream()
                .map(contestProblem -> buildCell(
                        contestProblem.getProblem(),
                        resultsByContestantAndProblem.get(resultKey(contestant.getId(), contestProblem.getProblem().getId()))
                ))
                .toList();

        int solvedCount = (int) cells.stream()
                .filter(cell -> cell.getStatus() == ContestantProblemResult.CellStatus.PASS)
                .count();
        int totalFailedAttempts = cells.stream()
                .mapToInt(ContestLeaderboardResponse.Cell::getFailedAttempts)
                .sum();
        Instant latestAcceptedAt = cells.stream()
                .map(ContestLeaderboardResponse.Cell::getAcceptedAt)
                .filter(acceptedAt -> acceptedAt != null)
                .max(Comparator.naturalOrder())
                .orElse(null);
        User user = contestant.getUser();

        return ContestLeaderboardResponse.Row.builder()
                .contestantId(contestant.getId())
                .userId(user.getId())
                .username(user.getUsername())
                .fullName(user.getFullName())
                .solvedCount(solvedCount)
                .totalFailedAttempts(totalFailedAttempts)
                .latestAcceptedAt(latestAcceptedAt)
                .cells(cells)
                .build();
    }

    private ContestLeaderboardResponse.Cell buildCell(Problem problem, ContestantProblemResult result) {
        if (result == null) {
            return ContestLeaderboardResponse.Cell.builder()
                    .problemId(problem.getId())
                    .status(ContestantProblemResult.CellStatus.NOT_ATTEMPTED)
                    .attempts(0)
                    .failedAttempts(0)
                    .build();
        }

        return ContestLeaderboardResponse.Cell.builder()
                .problemId(problem.getId())
                .status(result.getCellStatus())
                .attempts(result.getAttempts())
                .failedAttempts(result.getFailedAttempts())
                .acceptedAt(result.getAcceptedAt())
                .lastSubmissionId(result.getLastSubmissionId())
                .build();
    }

    private Comparator<ContestLeaderboardResponse.Row> leaderboardComparator() {
        return Comparator
                .comparing(ContestLeaderboardResponse.Row::getSolvedCount, Comparator.reverseOrder())
                .thenComparing(ContestLeaderboardResponse.Row::getTotalFailedAttempts)
                .thenComparing(
                        ContestLeaderboardResponse.Row::getLatestAcceptedAt,
                        Comparator.nullsLast(Comparator.naturalOrder())
                )
                .thenComparing(ContestLeaderboardResponse.Row::getUsername);
    }

    private List<ContestProblem> orderedContestProblems(Contest contest) {
        return contest.getContestProblems().stream()
                .sorted(Comparator
                        .comparing(ContestProblem::getOrderIndex, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(contestProblem -> contestProblem.getProblem().getTitle()))
                .toList();
    }

    private String resultKey(Integer contestantId, UUID problemId) {
        return contestantId + ":" + problemId;
    }

    private Instant eventTimeFor(Submission submission) {
        LocalDateTime createdAt = submission.getCreatedAt();
        if (createdAt == null) {
            return Instant.now();
        }

        return createdAt.atZone(ZoneId.systemDefault()).toInstant();
    }
}
