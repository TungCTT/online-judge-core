package com.caotung.judge.modules.worker.services;

import com.caotung.judge.modules.contest.service.LeaderboardService;
import com.caotung.judge.modules.problems.entity.Problem;
import com.caotung.judge.modules.problems.entity.TestCase;
import com.caotung.judge.modules.problems.repository.ProblemRepository;
import com.caotung.judge.modules.submissions.dto.SubmissionDetailDTO;
import com.caotung.judge.modules.submissions.entity.Submission;
import com.caotung.judge.modules.submissions.repository.SubmissionRepository;
import com.caotung.judge.modules.worker.dto.ExecutionStatus;
import com.caotung.judge.modules.worker.dto.JudgeRunResult;
import com.caotung.judge.modules.worker.dto.TestRunResult;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class JudgeService {
    private final SubmissionRepository submissionRepository;
    private final ProblemRepository problemRepository;
    private final CodeRunner codeRunner;
    private final LeaderboardService leaderboardService;

    @Async
    @Transactional
    public void judge(Submission submission) {
        submission.setStatus(Submission.SubmissionStatus.JUDGING);
        submissionRepository.save(submission);
        applyLeaderboardUpdate(submission);

        try {
            Problem problem = problemRepository.findById(submission.getProblem().getId())
                    .orElseThrow(() -> new IllegalStateException("Problem not found"));
            List<TestCase> testCases = problem.getTestCases();
            if (testCases == null || testCases.isEmpty()) {
                throw new IllegalStateException("Problem has no test cases");
            }

            JudgeRunResult runResult = codeRunner.run(
                    submission.getSourceCode(),
                    testCases,
                    problem.getTimeLimitMs(),
                    problem.getMemoryLimitMb()
            );
            applyRunResult(submission, testCases, runResult);
        } catch (Exception e) {
            log.error("Could not judge submission {}", submission.getId(), e);
            submission.setStatus(Submission.SubmissionStatus.SYSTEM_ERROR);
            submission.setErrorMessage(e.getMessage());
            submission.setScore(0.0);
        }

        submissionRepository.save(submission);
        applyLeaderboardUpdate(submission);
        log.info("Finished judging submission {} with status {}", submission.getId(), submission.getStatus());
    }

    private void applyLeaderboardUpdate(Submission submission) {
        try {
            leaderboardService.applySubmissionUpdate(submission);
        } catch (Exception e) {
            log.warn("Could not update leaderboard for submission {}", submission.getId(), e);
        }
    }

    private void applyRunResult(
            Submission submission,
            List<TestCase> testCases,
            JudgeRunResult runResult
    ) {
        if (hasText(runResult.getSystemError())) {
            submission.setStatus(Submission.SubmissionStatus.SYSTEM_ERROR);
            submission.setErrorMessage(runResult.getSystemError());
            submission.setScore(0.0);
            return;
        }

        if (!runResult.isCompilationSucceeded()) {
            submission.setStatus(Submission.SubmissionStatus.COMPILE_ERROR);
            submission.setErrorMessage(runResult.getCompilerOutput());
            submission.setResultDetails(new ArrayList<>());
            submission.setRunTimeMs(0);
            submission.setMemoryUsageKb(0);
            submission.setScore(0.0);
            return;
        }

        Map<UUID, TestCase> testCasesById = testCases.stream()
                .collect(Collectors.toMap(TestCase::getId, Function.identity()));
        List<SubmissionDetailDTO> details = new ArrayList<>();
        Submission.SubmissionStatus overallStatus = Submission.SubmissionStatus.ACCEPTED;
        String firstError = null;
        int maxTimeMs = 0;
        int maxMemoryKb = 0;

        for (TestRunResult testResult : runResult.getTestResults()) {
            TestCase testCase = testCasesById.get(testResult.getTestCaseId());
            if (testCase == null) {
                throw new IllegalStateException("Runner returned an unknown test case: " + testResult.getTestCaseId());
            }

            String actualOutput = normalizeOutput(testResult.getStdOut());
            String expectedOutput = normalizeOutput(testCase.getExpectedOutput());
            TestOutcome outcome = determineOutcome(testResult, actualOutput, expectedOutput);

            details.add(new SubmissionDetailDTO(
                    testCase.getId(),
                    outcome.detailStatus(),
                    Math.toIntExact(testResult.getTimeMs()),
                    Math.toIntExact(testResult.getMemoryBytes() / 1024),
                    actualOutput,
                    expectedOutput
            ));

            if (statusPriority(outcome.submissionStatus()) > statusPriority(overallStatus)) {
                overallStatus = outcome.submissionStatus();
            }
            if (firstError == null && hasText(testResult.getStdErr())) {
                firstError = testResult.getStdErr();
            }
            maxTimeMs = Math.max(maxTimeMs, Math.toIntExact(testResult.getTimeMs()));
            maxMemoryKb = Math.max(maxMemoryKb, Math.toIntExact(testResult.getMemoryBytes() / 1024));
        }

        submission.setResultDetails(details);
        submission.setRunTimeMs(maxTimeMs);
        submission.setMemoryUsageKb(maxMemoryKb);
        submission.setStatus(overallStatus);
        submission.setErrorMessage(firstError);
        submission.setScore(overallStatus == Submission.SubmissionStatus.ACCEPTED ? 100.0 : 0.0);
    }

    private TestOutcome determineOutcome(
            TestRunResult result,
            String actualOutput,
            String expectedOutput
    ) {
        return switch (result.getStatus()) {
            case TIME_LIMIT_EXCEEDED -> new TestOutcome(
                    "TLE",
                    Submission.SubmissionStatus.TIME_LIMIT_EXCEEDED
            );
            case MEMORY_LIMIT_EXCEEDED -> new TestOutcome(
                    "MLE",
                    Submission.SubmissionStatus.MEMORY_LIMIT_EXCEEDED
            );
            case RUNTIME_ERROR -> new TestOutcome(
                    "RTE",
                    Submission.SubmissionStatus.RUNTIME_ERROR
            );
            case COMPLETED -> actualOutput.equals(expectedOutput)
                    ? new TestOutcome("ACCEPTED", Submission.SubmissionStatus.ACCEPTED)
                    : new TestOutcome("WA", Submission.SubmissionStatus.WRONG_ANSWER);
        };
    }

    private int statusPriority(Submission.SubmissionStatus status) {
        return switch (status) {
            case ACCEPTED -> 0;
            case WRONG_ANSWER -> 1;
            case RUNTIME_ERROR -> 2;
            case TIME_LIMIT_EXCEEDED -> 3;
            case MEMORY_LIMIT_EXCEEDED -> 4;
            case COMPILE_ERROR -> 5;
            case SYSTEM_ERROR -> 6;
            case PENDING, JUDGING -> -1;
        };
    }

    private String normalizeOutput(String output) {
        return output == null ? "" : output.trim();
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private record TestOutcome(
            String detailStatus,
            Submission.SubmissionStatus submissionStatus
    ) {
    }
}
