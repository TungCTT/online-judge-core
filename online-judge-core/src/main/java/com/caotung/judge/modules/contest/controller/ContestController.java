package com.caotung.judge.modules.contest.controller;

import com.caotung.judge.modules.contest.dto.ContestResponse;
import com.caotung.judge.modules.contest.dto.CreateContestRequest;
import com.caotung.judge.modules.contest.service.ContestService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/contests")
@RequiredArgsConstructor
public class ContestController {
    private final ContestService contestService;

    @PostMapping
    public ContestResponse createContest(@RequestBody CreateContestRequest request) {
        return contestService.createContest(request);
    }
}
