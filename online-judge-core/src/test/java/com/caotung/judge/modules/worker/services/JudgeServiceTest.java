package com.caotung.judge.modules.worker.services;

import com.caotung.judge.modules.contest.service.LeaderboardService;
import com.caotung.judge.modules.problems.entity.Problem;
import com.caotung.judge.modules.problems.entity.TestCase;
import com.caotung.judge.modules.problems.repository.ProblemRepository;
import com.caotung.judge.modules.submissions.entity.Submission;
import com.caotung.judge.modules.submissions.repository.SubmissionRepository;
import com.caotung.judge.modules.worker.dto.ExecutionStatus;
import com.caotung.judge.modules.worker.dto.JudgeRunResult;
import com.caotung.judge.modules.worker.dto.TestRunResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JudgeServiceTest {
    @Mock
    private SubmissionRepository submissionRepository;

    @Mock
    private ProblemRepository problemRepository;

    @Mock
    private CodeRunner codeRunner;

    @Mock
    private LeaderboardService leaderboardService;

    @InjectMocks
    private JudgeService judgeService;

    private Problem problem;
    private Submission submission;
    private TestCase firstTestCase;
    private TestCase secondTestCase;

    @BeforeEach
    void setUp() {
        firstTestCase = testCase("1 2", "3");
        secondTestCase = testCase("10 20", "30");
        problem = Problem.builder()
                .title("Sum")
                .slug("sum")
                .timeLimitMs(1_000)
                .memoryLimitMb(256)
                .testCases(List.of(firstTestCase, secondTestCase))
                .build();
        problem.setId(UUID.randomUUID());
        submission = Submission.builder()
                .problem(problem)
                .sourceCode("public class Main {}")
                .language(Submission.Language.JAVA)
                .status(Submission.SubmissionStatus.PENDING)
                .build();
        submission.setId(UUID.randomUUID());

        when(problemRepository.findById(problem.getId())).thenReturn(Optional.of(problem));
    }

    @Test
    void compilesOnceAndAggregatesAcceptedAndWrongAnswerResults() {
        when(codeRunner.run(any(), any(), any(), any())).thenReturn(JudgeRunResult.builder()
                .compilationSucceeded(true)
                .testResults(List.of(
                        completed(firstTestCase, "3\n"),
                        completed(secondTestCase, "31\n")
                ))
                .build());

        judgeService.judge(submission);

        assertThat(submission.getStatus()).isEqualTo(Submission.SubmissionStatus.WRONG_ANSWER);
        assertThat(submission.getResultDetails())
                .extracting(detail -> detail.getStatus())
                .containsExactly("ACCEPTED", "WA");
        assertThat(submission.getScore()).isZero();
        verify(codeRunner, times(1)).run(any(), any(), any(), any());
    }

    @Test
    void preservesTimeLimitExceededAsSubmissionStatus() {
        TestRunResult timeout = TestRunResult.builder()
                .testCaseId(firstTestCase.getId())
                .status(ExecutionStatus.TIME_LIMIT_EXCEEDED)
                .stdOut("")
                .stdErr("")
                .timeMs(1_000)
                .build();
        when(codeRunner.run(any(), any(), any(), any())).thenReturn(JudgeRunResult.builder()
                .compilationSucceeded(true)
                .testResults(List.of(timeout))
                .build());

        judgeService.judge(submission);

        assertThat(submission.getStatus()).isEqualTo(Submission.SubmissionStatus.TIME_LIMIT_EXCEEDED);
        assertThat(submission.getResultDetails().getFirst().getStatus()).isEqualTo("TLE");
    }

    @Test
    void storesCompilerOutputForCompileError() {
        when(codeRunner.run(any(), any(), any(), any())).thenReturn(JudgeRunResult.builder()
                .compilationSucceeded(false)
                .compilerOutput("Main.java:1: error: ';' expected")
                .build());

        judgeService.judge(submission);

        assertThat(submission.getStatus()).isEqualTo(Submission.SubmissionStatus.COMPILE_ERROR);
        assertThat(submission.getErrorMessage()).contains("';' expected");
        assertThat(submission.getResultDetails()).isEmpty();
    }

    private TestCase testCase(String input, String expectedOutput) {
        TestCase testCase = TestCase.builder()
                .inputData(input)
                .expectedOutput(expectedOutput)
                .build();
        testCase.setId(UUID.randomUUID());
        return testCase;
    }

    private TestRunResult completed(TestCase testCase, String output) {
        return TestRunResult.builder()
                .testCaseId(testCase.getId())
                .status(ExecutionStatus.COMPLETED)
                .stdOut(output)
                .stdErr("")
                .timeMs(25)
                .memoryBytes(0)
                .build();
    }
}
