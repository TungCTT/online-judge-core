package com.caotung.judge.modules.contest.service;

import com.caotung.judge.modules.contest.dto.ContestResponse;
import com.caotung.judge.modules.contest.dto.CreateContestRequest;
import com.caotung.judge.modules.contest.entity.Contest;
import com.caotung.judge.modules.contest.entity.ContestProblem;
import com.caotung.judge.modules.contest.repository.ContestRepository;
import com.caotung.judge.modules.problems.entity.Problem;
import com.caotung.judge.modules.problems.repository.ProblemRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ContestService {
    private final ContestRepository contestRepository;
    private final ProblemRepository problemRepository;

    @Transactional
    public ContestResponse createContest(CreateContestRequest request) {
        List<CreateContestRequest.ContestProblemRequest> problemRequests = normalizeProblemRequests(request);
        Map<UUID, Problem> problemsById = loadProblems(problemRequests);

        Contest contest = Contest.builder()
                .name(request.getName())
                .description(request.getDescription())
                .startTime(parseDate(request.getStartTime(), "startTime"))
                .endTime(parseDate(request.getEndTime(), "endTime"))
                .duration(request.getDuration())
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

    private Date parseDate(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            return null;
        }

        try {
            return Date.from(Instant.parse(value));
        } catch (DateTimeParseException ignored) {
        }

        try {
            LocalDateTime localDateTime = LocalDateTime.parse(value);
            return Date.from(localDateTime.atZone(ZoneId.systemDefault()).toInstant());
        } catch (DateTimeParseException e) {
            throw new RuntimeException("Invalid " + fieldName + " format");
        }
    }
}
