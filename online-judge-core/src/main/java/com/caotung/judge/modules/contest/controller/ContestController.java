package com.caotung.judge.modules.contest.controller;

import com.caotung.judge.modules.contest.dto.ContestJoinRequest;
import com.caotung.judge.modules.contest.dto.ContestJoinResponse;
import com.caotung.judge.modules.contest.dto.ContestLeaderboardResponse;
import com.caotung.judge.modules.contest.dto.ContestResponse;
import com.caotung.judge.modules.contest.dto.CreateContestRequest;
import com.caotung.judge.modules.contest.entity.Contestant;
import com.caotung.judge.modules.contest.service.ContestService;
import com.caotung.judge.modules.contest.service.LeaderboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/contests")
@RequiredArgsConstructor
public class ContestController {
    private final ContestService contestService;
    private final LeaderboardService leaderboardService;

    @GetMapping
    public List<ContestResponse> getContests() {
        return contestService.getContests();
    }

    @PostMapping
    public ContestResponse createContest(@RequestBody CreateContestRequest request) {
        return contestService.createContest(request);
    }

    @PostMapping("/join")
    public ContestJoinResponse joinContest(@RequestBody ContestJoinRequest request) {
        return contestService.joinContest(request);
    }

    @GetMapping("/{contestId}")
    public ContestResponse getContest(@PathVariable UUID contestId) {
        return contestService.getContest(contestId);
    }

    @GetMapping("/code/{contestCode}")
    public ContestResponse getContestByCode(@PathVariable String contestCode) {
        return contestService.getContestByCode(contestCode);
    }

    @PostMapping("/{contestId}/start-now")
    public ContestResponse startContestNow(@PathVariable UUID contestId) {
        return contestService.startContestNow(contestId);
    }

    @PostMapping("/{contestId}/end-now")
    public ContestResponse endContestNow(@PathVariable UUID contestId) {
        return contestService.endContestNow(contestId);
    }

    @GetMapping("/{contestId}/leaderboard")
    public ContestLeaderboardResponse getLeaderboard(@PathVariable UUID contestId) {
        return leaderboardService.getLeaderboard(contestId);
    }

    @GetMapping("/code/{contestCode}/contestants")
    public List<Contestant> getContestantsByContestCode(@PathVariable("contestCode") String contestCode) {
        return contestService.getContestantsByContestCode(contestCode);
    }
}
