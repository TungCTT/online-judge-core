package com.caotung.judge.modules.contest.controller;

import com.caotung.judge.modules.submissions.dto.SubmissionRequest;
import com.caotung.judge.modules.submissions.entity.Submission;
import com.caotung.judge.modules.submissions.service.SubmissionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/contests/{contestId}/submissions")
@RequiredArgsConstructor
public class ContestSubmissionController {
    private final SubmissionService submissionService;

    @PostMapping
    public Submission submitContest(
            @PathVariable UUID contestId,
            @RequestBody SubmissionRequest request
    ) {
        return submissionService.submitContest(contestId, request);
    }
}
