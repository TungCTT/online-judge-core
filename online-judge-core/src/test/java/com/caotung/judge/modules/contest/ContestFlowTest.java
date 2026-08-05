package com.caotung.judge.modules.contest;

import com.caotung.judge.common.enums.ContestStatus;
import com.caotung.judge.modules.contest.dto.ContestJoinRequest;
import com.caotung.judge.modules.contest.dto.ContestJoinResponse;
import com.caotung.judge.modules.contest.dto.ContestResponse;
import com.caotung.judge.modules.contest.dto.CreateContestRequest;
import com.caotung.judge.modules.contest.entity.Contest;
import com.caotung.judge.modules.contest.entity.ContestProblem;
import com.caotung.judge.modules.contest.entity.Contestant;
import com.caotung.judge.modules.contest.repository.ContestRepository;
import com.caotung.judge.modules.contest.repository.ContestantRepository;
import com.caotung.judge.modules.contest.service.ContestService;
import com.caotung.judge.modules.contest.service.LeaderboardService;
import com.caotung.judge.modules.problems.entity.Problem;
import com.caotung.judge.modules.problems.repository.ProblemRepository;
import com.caotung.judge.modules.submissions.dto.SubmissionRequest;
import com.caotung.judge.modules.submissions.entity.Submission;
import com.caotung.judge.modules.submissions.repository.SubmissionRepository;
import com.caotung.judge.modules.submissions.service.SubmissionService;
import com.caotung.judge.modules.user.entity.User;
import com.caotung.judge.modules.user.repository.UserRepository;
import com.caotung.judge.modules.worker.services.JudgeService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ContestFlowTest {
    @Mock
    private ContestRepository contestRepository;

    @Mock
    private ProblemRepository problemRepository;

    @Mock
    private ContestantRepository contestantRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private SubmissionRepository submissionRepository;

    @Mock
    private JudgeService judgeService;

    @Mock
    private LeaderboardService leaderboardService;

    private ContestService contestService;
    private SubmissionService submissionService;

    private User creator;
    private User contestantUser;
    private Problem problem;

    @BeforeEach
    void setUp() {
        contestService = new ContestService(
                contestRepository,
                problemRepository,
                contestantRepository,
                userRepository
        );
        submissionService = new SubmissionService(
                submissionRepository,
                userRepository,
                judgeService,
                problemRepository,
                contestRepository,
                contestantRepository,
                leaderboardService
        );

        creator = user("creator", User.Role.MEMBER);
        contestantUser = user("contestant", User.Role.MEMBER);
        problem = Problem.builder()
                .title("A + B")
                .slug("a-plus-b")
                .timeLimitMs(1_000)
                .memoryLimitMb(256)
                .build();
        problem.setId(UUID.randomUUID());
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void fullContestFlowCreatesJoinsStartsAndSubmitsWithMockedJudge() {
        authenticateAs(creator);
        when(userRepository.findByUsername(creator.getUsername())).thenReturn(Optional.of(creator));
        when(problemRepository.findById(problem.getId())).thenReturn(Optional.of(problem));
        when(contestRepository.save(any(Contest.class))).thenAnswer(invocation -> {
            Contest contest = invocation.getArgument(0);
            if (contest.getId() == null) {
                contest.setId(UUID.randomUUID());
            }
            return contest;
        });

        ContestResponse createdContestResponse = contestService.createContest(createContestRequest());

        ArgumentCaptor<Contest> contestCaptor = ArgumentCaptor.forClass(Contest.class);
        verify(contestRepository).save(contestCaptor.capture());
        Contest contest = contestCaptor.getValue();

        assertThat(createdContestResponse.getStatus()).isEqualTo(ContestStatus.INACTIVE);
        assertThat(createdContestResponse.getContestCode()).isEqualTo(contest.getContestCode());
        assertThat(contest.getStatus()).isEqualTo(ContestStatus.INACTIVE);
        assertThat(contest.getCreator()).isEqualTo(creator);
        assertThat(contest.getContestProblems()).hasSize(1);

        authenticateAs(contestantUser);
        when(userRepository.findByUsername(contestantUser.getUsername())).thenReturn(Optional.of(contestantUser));
        when(contestRepository.tryReserveSlot(contest.getContestCode())).thenReturn(1);
        when(contestRepository.findByContestCode(contest.getContestCode())).thenReturn(contest);
        when(contestantRepository.countByContest(contest)).thenReturn(0);
        when(contestantRepository.save(any(Contestant.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ContestJoinRequest joinRequest = new ContestJoinRequest();
        joinRequest.setContestCode(contest.getContestCode());

        ContestJoinResponse joinResponse = contestService.joinContest(joinRequest);

        ArgumentCaptor<Contestant> contestantCaptor = ArgumentCaptor.forClass(Contestant.class);
        verify(contestantRepository).save(contestantCaptor.capture());
        Contestant contestant = contestantCaptor.getValue();
        assertThat(contestant.getContest()).isEqualTo(contest);
        assertThat(contestant.getUser()).isEqualTo(contestantUser);
        assertThat(contestant.getPosition()).isEqualTo(1);
        assertThat(joinResponse.getContestId()).isEqualTo(contest.getId());

        authenticateAs(creator);
        when(contestRepository.findById(contest.getId())).thenReturn(Optional.of(contest));

        ContestResponse startedContestResponse = contestService.startContestNow(contest.getId());

        assertThat(startedContestResponse.getStatus()).isEqualTo(ContestStatus.ACTIVE);
        assertThat(contest.getStatus()).isEqualTo(ContestStatus.ACTIVE);
        assertThat(contest.getStartTime()).isNotNull();

        authenticateAs(contestantUser);
        when(userRepository.findByUsername(contestantUser.getUsername())).thenReturn(Optional.of(contestantUser));
        when(contestRepository.findByIdWithProblems(contest.getId())).thenReturn(Optional.of(contest));
        when(contestantRepository.existsByContestAndUser(contest, contestantUser)).thenReturn(true);
        when(submissionRepository.save(any(Submission.class))).thenAnswer(invocation -> {
            Submission submission = invocation.getArgument(0);
            submission.setId(UUID.randomUUID());
            return submission;
        });

        Submission savedSubmission = submissionService.submitContest(contest.getId(), submissionRequest());

        assertThat(savedSubmission.getType()).isEqualTo(Submission.SubmissionType.CONTEST);
        assertThat(savedSubmission.getStatus()).isEqualTo(Submission.SubmissionStatus.PENDING);
        assertThat(savedSubmission.getContest()).isEqualTo(contest);
        assertThat(savedSubmission.getProblem()).isEqualTo(problem);
        assertThat(savedSubmission.getUser()).isEqualTo(contestantUser);
        verify(judgeService).judge(savedSubmission);
    }

    private CreateContestRequest createContestRequest() {
        CreateContestRequest request = new CreateContestRequest();
        request.setName("Weekly Contest");
        request.setDescription("Mocked full flow contest");
        request.setParticipants(10);
        request.setPublic(true);
        request.setStartTime(Instant.now().plusSeconds(3_600).toString());
        request.setEndTime(Instant.now().plusSeconds(7_200).toString());
        request.setProblemIds(List.of(problem.getId()));
        return request;
    }

    private SubmissionRequest submissionRequest() {
        SubmissionRequest request = new SubmissionRequest();
        request.setProblemId(problem.getId());
        request.setLanguage("JAVA");
        request.setSourceCode("public class Main { public static void main(String[] args) {} }");
        return request;
    }

    private User user(String username, User.Role role) {
        User user = User.builder()
                .username(username)
                .password("encoded-password")
                .email(username + "@example.com")
                .role(role)
                .isActive(true)
                .build();
        user.setId(UUID.randomUUID());
        return user;
    }

    private void authenticateAs(User user) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user.getUsername(), null)
        );
    }
}
