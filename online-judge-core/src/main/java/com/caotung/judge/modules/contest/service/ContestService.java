package com.caotung.judge.modules.contest.service;

import com.caotung.judge.common.enums.ContestStatus;
import com.caotung.judge.common.helper.RoomCodeGenerator;
import com.caotung.judge.modules.contest.dto.ContestJoinRequest;
import com.caotung.judge.modules.contest.dto.ContestJoinResponse;
import com.caotung.judge.modules.contest.dto.ContestResponse;
import com.caotung.judge.modules.contest.dto.CreateContestRequest;
import com.caotung.judge.modules.contest.entity.Contest;
import com.caotung.judge.modules.contest.entity.ContestProblem;
import com.caotung.judge.modules.contest.entity.Contestant;
import com.caotung.judge.modules.contest.repository.ContestRepository;
import com.caotung.judge.modules.contest.repository.ContestantRepository;
import com.caotung.judge.modules.problems.entity.Problem;
import com.caotung.judge.modules.problems.repository.ProblemRepository;
import com.caotung.judge.modules.user.entity.User;
import com.caotung.judge.modules.user.repository.UserRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ContestService {
    private final ContestRepository contestRepository;
    private final ProblemRepository problemRepository;
    private final ContestantRepository contestantRepository;
    private final UserRepository userRepository;

    @Transactional
    public List<ContestResponse> getContests() {
        User currentUser = getCurrentUser();
        return contestRepository.findAll().stream()
                .filter(contest -> canViewContest(contest, currentUser))
                .map(ContestResponse::from)
                .toList();
    }

    @Transactional
    public ContestResponse getContest(UUID contestId) {
        User currentUser = getCurrentUser();
        Contest contest = contestRepository.findByIdWithProblems(contestId)
                .orElseThrow(() -> new RuntimeException("Contest not found: " + contestId));

        validateCanViewContest(contest, currentUser);
        return ContestResponse.from(contest);
    }

    @Transactional
    public ContestResponse getContestByCode(String contestCode) {
//        User currentUser = getCurrentUser();
        Contest contest = getContestByCodeOrThrow(contestCode);

//        validateCanViewContest(contest, currentUser);
        return ContestResponse.from(contest);
    }

    @Transactional
    public ContestResponse createContest(CreateContestRequest request) {
        User creator = getCurrentUser();
        List<CreateContestRequest.ContestProblemRequest> problemRequests = normalizeProblemRequests(request);
        Map<UUID, Problem> problemsById = loadProblems(problemRequests);

        Contest contest = Contest.builder()
                .name(request.getName())
                .contestCode(new RoomCodeGenerator().generate())
                .participants(request.getParticipants())
                .description(request.getDescription())
                .isPublic(request.isPublic())
                .startTime(parseInstant(request.getStartTime(), "startTime"))
                .endTime(parseInstant(request.getEndTime(), "endTime"))
                .duration(request.getDuration())
                .creator(creator)
                .build();

        List<ContestProblem> contestProblems = new ArrayList<>();
        for (int i = 0; i < problemRequests.size(); i++) {
            CreateContestRequest.ContestProblemRequest problemRequest = problemRequests.get(i);
            Problem problem = problemsById.get(problemRequest.getProblemId());

            contestProblems.add(ContestProblem.builder()
                    .contest(contest)
                    .problem(problem)
                    .orderIndex(problemRequest.getOrderIndex() != null ? problemRequest.getOrderIndex() : i + 1)
                    .score(problemRequest.getScore())
                    .build());
        }

        contest.setContestProblems(contestProblems);
        return ContestResponse.from(contestRepository.save(contest));
    }

    @Transactional
    public ContestResponse startContestNow(UUID contestId) {
        User currentUser = getCurrentUser();
        Contest contest = contestRepository.findById(contestId)
                .orElseThrow(() -> new RuntimeException("Contest not found: " + contestId));

        validateContestOwner(contest, currentUser, "start");
        if (contest.getStatus() == ContestStatus.COMPLETED) {
            throw new RuntimeException("Completed contest cannot be started");
        }

        if (contest.getStatus() == ContestStatus.ACTIVE) {
            throw new RuntimeException("Contest is already active");
        }

        Instant now = Instant.now();
        if (contest.getEndTime() != null && !now.isBefore(contest.getEndTime())) {
            throw new RuntimeException("Contest has already ended");
        }

        contest.setStartTime(now);
        contest.setStatus(ContestStatus.ACTIVE);
        return ContestResponse.from(contestRepository.save(contest));
    }

    @Transactional
    public ContestResponse endContestNow(UUID contestId) {
        User currentUser = getCurrentUser();
        Contest contest = contestRepository.findById(contestId)
                .orElseThrow(() -> new RuntimeException("Contest not found: " + contestId));

        validateContestOwner(contest, currentUser, "end");
        if (contest.getStatus() == ContestStatus.COMPLETED) {
            throw new RuntimeException("Contest is already completed");
        }

        Instant now = Instant.now();
        contest.setEndTime(now);
        contest.setStatus(ContestStatus.COMPLETED);
        return ContestResponse.from(contestRepository.save(contest));
    }

    @Transactional
    public ContestJoinResponse joinContest(ContestJoinRequest request) {
        User currentUser = getCurrentUser();
        Contest contest = getContestByCodeOrThrow(request.getContestCode());

        if (contestantRepository.existsByContestAndUser(contest, currentUser)) {
            throw new RuntimeException("User has already joined this contest");
        }

        int updated = contestRepository.tryReserveSlot(request.getContestCode());
        if (updated == 0) {
            throw new RuntimeException("Contest is full or does not exist");
        }

        Contest reservedContest = getContestByCodeOrThrow(request.getContestCode());
        Contestant contestant = Contestant.builder()
                .contest(reservedContest)
                .user(currentUser)
                .position(contestantRepository.countByContest(reservedContest) + 1)
                .build();
        contestantRepository.save(contestant);
        return ContestJoinResponse.from(contestant);
    }

    public List<Contestant> getContestantsByContestCode(String contestCode) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        UserDetails userDetails = (UserDetails) auth.getPrincipal();
        if(userDetails == null) {
            throw new RuntimeException("User is not authenticated");
        }
        User user = userRepository.findByUsername(userDetails.getUsername()).orElseThrow(() -> new RuntimeException("User not found"));
        Contest contest = contestRepository.findByContestCode(contestCode);
        if (contest == null) {
            throw new RuntimeException("Contest not found");
        }
        if (!contest.isPublic() && !contestantRepository.existsByContestAndUser(contest, user) ) {
            throw new RuntimeException("Contest is private");
        }
        return contestantRepository.findByContest(contest);

    }

    private Contest getContestByCodeOrThrow(String contestCode) {
        if (contestCode == null || contestCode.isBlank()) {
            throw new RuntimeException("Contest code is required");
        }

        Contest contest = contestRepository.findByContestCode(contestCode);
        if (contest == null) {
            throw new RuntimeException("Contest not found");
        }

        return contest;
    }

    private void validateCanViewContest(Contest contest, User currentUser) {
        if (!canViewContest(contest, currentUser)) {
            throw new RuntimeException("Contest is private");
        }
    }

    private boolean canViewContest(Contest contest, User currentUser) {
        return contest.isPublic()
                || currentUser.getRole() == User.Role.ADMIN
                || isContestCreator(contest, currentUser)
                || contestantRepository.existsByContestAndUser(contest, currentUser);
    }

    private User getCurrentUser() {
        String username = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new RuntimeException("User not found: " + username));
    }

    private void validateContestOwner(Contest contest, User currentUser, String action) {
        boolean isCreator = isContestCreator(contest, currentUser);
        boolean isAdmin = currentUser.getRole() == User.Role.ADMIN;
        if (!isCreator && !isAdmin) {
            throw new RuntimeException("Only the contest creator can " + action + " this contest");
        }
    }

    private boolean isContestCreator(Contest contest, User currentUser) {
        User creator = contest.getCreator();
        return creator != null && creator.getId().equals(currentUser.getId());
    }

    private List<CreateContestRequest.ContestProblemRequest> normalizeProblemRequests(CreateContestRequest request) {
        if (request.getProblems() != null && !request.getProblems().isEmpty()) {
            return request.getProblems();
        }

        if (request.getProblemIds() == null || request.getProblemIds().isEmpty()) {
            throw new RuntimeException("Contest must contain at least one problem");
        }

        List<CreateContestRequest.ContestProblemRequest> problemRequests = new ArrayList<>();
        for (int i = 0; i < request.getProblemIds().size(); i++) {
            CreateContestRequest.ContestProblemRequest problemRequest =
                    new CreateContestRequest.ContestProblemRequest();
            problemRequest.setProblemId(request.getProblemIds().get(i));
            problemRequest.setOrderIndex(i + 1);
            problemRequests.add(problemRequest);
        }

        return problemRequests;
    }

    private Map<UUID, Problem> loadProblems(List<CreateContestRequest.ContestProblemRequest> problemRequests) {
        Map<UUID, Problem> problemsById = new LinkedHashMap<>();

        for (CreateContestRequest.ContestProblemRequest problemRequest : problemRequests) {
            UUID problemId = problemRequest.getProblemId();
            if (problemId == null) {
                throw new RuntimeException("Problem id is required");
            }

            if (problemsById.containsKey(problemId)) {
                throw new RuntimeException("Duplicate problem in contest: " + problemId);
            }

            Problem problem = problemRepository.findById(problemId)
                    .orElseThrow(() -> new RuntimeException("Problem not found: " + problemId));
            problemsById.put(problemId, problem);
        }

        return problemsById;
    }

    private Instant parseInstant(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            return null;
        }

        try {
            return Instant.parse(value);
        } catch (DateTimeParseException ignored) {
        }

        try {
            LocalDateTime localDateTime = LocalDateTime.parse(value);
            return localDateTime.atZone(ZoneId.systemDefault()).toInstant();
        } catch (DateTimeParseException e) {
            throw new RuntimeException("Invalid " + fieldName + " format");
        }
    }
}
