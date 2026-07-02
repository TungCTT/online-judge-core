package com.caotung.judge.modules.worker.services;

import com.caotung.judge.modules.problems.entity.TestCase;
import com.caotung.judge.modules.worker.dto.JudgeRunResult;

import java.util.List;

public interface CodeRunner {
    JudgeRunResult run(
            String sourceCode,
            List<TestCase> testCases,
            Integer timeLimitMs,
            Integer memoryLimitMb
    );
}
