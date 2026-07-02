package com.caotung.judge.modules.worker.dto;

import lombok.Builder;
import lombok.Data;

import java.util.UUID;

@Data
@Builder
public class TestRunResult {
    private UUID testCaseId;
    private ExecutionStatus status;
    private String stdOut;
    private String stdErr;
    private long timeMs;
    private long memoryBytes;
}
