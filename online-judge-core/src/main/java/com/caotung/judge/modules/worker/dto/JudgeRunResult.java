package com.caotung.judge.modules.worker.dto;

import lombok.Builder;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
@Builder
public class JudgeRunResult {
    private boolean compilationSucceeded;
    private String compilerOutput;
    @Builder.Default
    private List<TestRunResult> testResults = new ArrayList<>();
    private String systemError;
}
