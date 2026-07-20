package com.caotung.judge.modules.contest.controller;

import com.caotung.judge.modules.contest.dto.ContestJoinRequest;
import com.caotung.judge.modules.contest.dto.ContestJoinResponse;
import com.caotung.judge.modules.contest.dto.ContestResponse;
import com.caotung.judge.modules.contest.dto.CreateContestRequest;
import com.caotung.judge.modules.contest.entity.Contestant;
import com.caotung.judge.modules.contest.service.ContestService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.UUID;

@RestController
@RequestMapping("/api/contests")
@RequiredArgsConstructor
public class ContestController {
    private final ContestService contestService;

    @PostMapping
    public ContestResponse createContest(@RequestBody CreateContestRequest request) {
        return contestService.createContest(request);
    }

    @PostMapping("/join")
    public ContestJoinResponse joinContest(@RequestBody ContestJoinRequest request) {
        return contestService.joinContest(request);
    }

    @PostMapping("/{contestId}/start-now")
    public ContestResponse startContestNow(@PathVariable UUID contestId) {
        return contestService.startContestNow(contestId);
    }

    @PostMapping("/{contestId}/end-now")
    public ContestResponse endContestNow(@PathVariable UUID contestId) {
        return contestService.endContestNow(contestId);
    }

    @GetMapping("/{contestCode}")
    public ArrayList<Contestant> getContestantsByContestCode(@PathVariable("contestCode") String contestCode) {
        return contestService.getContestantsByContestCode(contestCode);
    }
}
