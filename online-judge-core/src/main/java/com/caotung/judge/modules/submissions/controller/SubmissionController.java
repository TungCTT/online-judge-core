package com.caotung.judge.modules.submissions.controller;

import com.caotung.judge.modules.submissions.dto.SubmissionRequest;
import com.caotung.judge.modules.submissions.entity.Submission;
import com.caotung.judge.modules.submissions.service.SubmissionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/submissions")
@RequiredArgsConstructor
public class SubmissionController {
    private final SubmissionService submissionService;

    @PostMapping
    public Submission submit(@RequestBody SubmissionRequest request) {
        return submissionService.submitPractice(request);
    }

    @PostMapping("/practice")
    public Submission submitPractice(@RequestBody SubmissionRequest request) {
        return submissionService.submitPractice(request);
    }

    @GetMapping
    public List<Submission> getSubmissions() {
        return submissionService.getCurrentUserSubmissions();
    }
}
