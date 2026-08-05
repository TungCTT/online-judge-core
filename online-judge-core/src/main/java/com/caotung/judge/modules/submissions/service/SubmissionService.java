package com.caotung.judge.modules.submissions.service;

import com.caotung.judge.common.enums.ContestStatus;
import com.caotung.judge.modules.contest.entity.Contest;
import com.caotung.judge.modules.contest.repository.ContestRepository;
import com.caotung.judge.modules.contest.repository.ContestantRepository;
import com.caotung.judge.modules.contest.service.LeaderboardService;
import com.caotung.judge.modules.problems.entity.Problem;
import com.caotung.judge.modules.problems.repository.ProblemRepository;
import com.caotung.judge.modules.submissions.dto.SubmissionRequest;
import com.caotung.judge.modules.submissions.entity.Submission;
import com.caotung.judge.modules.submissions.repository.SubmissionRepository;
import com.caotung.judge.modules.user.entity.User;
import com.caotung.judge.modules.user.repository.UserRepository;
import com.caotung.judge.modules.worker.services.JudgeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class SubmissionService {

    private final SubmissionRepository submissionRepository;
    private final UserRepository userRepository;
    private final JudgeService judgeService;
    private final ProblemRepository problemRepository;
    private final ContestRepository contestRepository;
    private final ContestantRepository contestantRepository;
    private final LeaderboardService leaderboardService;

    public Submission submitCode(SubmissionRequest request) {
        return submitPractice(request);
    }

    public Submission submitPractice(SubmissionRequest request) {
        User user = getCurrentUser();
        Problem problem = getProblem(request.getProblemId());

        Submission submission = buildSubmission(request, user, problem, Submission.SubmissionType.PRACTICE, null);
        return saveAndJudge(submission);
    }

    public Submission submitContest(UUID contestId, SubmissionRequest request) {
        User user = getCurrentUser();
        Problem problem = getProblem(request.getProblemId());
        Contest contest = getContestWithProblems(contestId);

        validateContestSubmission(contest, user, problem);

        Submission submission = buildSubmission(request, user, problem, Submission.SubmissionType.CONTEST, contest);
        return saveAndJudge(submission);
    }

    public List<Submission> getCurrentUserSubmissions() {
        return submissionRepository.findByUserOrderByCreatedAtDesc(getCurrentUser());
    }

    private User getCurrentUser() {
        String username = SecurityContextHolder.getContext().getAuthentication().getName();

        return userRepository.findByUsername(username)
                .orElseThrow(() -> new RuntimeException("User not found: " + username));
    }

    private Problem getProblem(UUID problemId) {
        if (problemId == null) {
            throw new RuntimeException("Problem id is required");
        }

        return problemRepository.findById(problemId)
                .orElseThrow(() -> new RuntimeException("Problem not found: " + problemId));
    }

    private Contest getContestWithProblems(UUID contestId) {
        if (contestId == null) {
            throw new RuntimeException("Contest id is required");
        }

        return contestRepository.findByIdWithProblems(contestId)
                .orElseThrow(() -> new RuntimeException("Contest not found: " + contestId));
    }

    private Submission buildSubmission(
            SubmissionRequest request,
            User user,
            Problem problem,
            Submission.SubmissionType type,
            Contest contest
    ) {
        return Submission.builder()
                .problem(problem)
                .contest(contest)
                .user(user)
                .sourceCode(request.getSourceCode())
                .language(parseLanguage(request.getLanguage()))
                .type(type)
                .status(Submission.SubmissionStatus.PENDING)
                .build();
    }

    private Submission.Language parseLanguage(String language) {
        if (language == null || language.isBlank()) {
            throw new RuntimeException("Language is required");
        }

        try {
            return Submission.Language.valueOf(language.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new RuntimeException("Unsupported language: " + language);
        }
    }

    private void validateContestSubmission(Contest contest, User user, Problem problem) {
        if (contest.getStatus() != ContestStatus.ACTIVE) {
            throw new RuntimeException("Contest is not active");
        }

        Instant now = Instant.now();
        if (contest.getStartTime() != null && now.isBefore(contest.getStartTime())) {
            throw new RuntimeException("Contest has not started");
        }

        if (contest.getEndTime() != null && !now.isBefore(contest.getEndTime())) {
            throw new RuntimeException("Contest has ended");
        }

        if (!contestantRepository.existsByContestAndUser(contest, user)) {
            throw new RuntimeException("User is not registered for this contest");
        }

        boolean problemBelongsToContest = contest.getContestProblems() != null
                && contest.getContestProblems().stream()
                .anyMatch(contestProblem -> contestProblem.getProblem().getId().equals(problem.getId()));

        if (!problemBelongsToContest) {
            throw new RuntimeException("Problem does not belong to this contest");
        }
    }

    private Submission saveAndJudge(Submission submission) {
        Submission savedSubmission = submissionRepository.save(submission);
        try {
            leaderboardService.applySubmissionUpdate(savedSubmission);
        } catch (Exception e) {
            log.warn("Could not update leaderboard for pending submission {}", savedSubmission.getId(), e);
        }
        judgeService.judge(savedSubmission);

        return savedSubmission;
    }
}
