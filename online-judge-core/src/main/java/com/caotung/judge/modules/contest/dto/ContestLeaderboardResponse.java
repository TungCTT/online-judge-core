package com.caotung.judge.modules.contest.dto;

import com.caotung.judge.modules.contest.entity.ContestantProblemResult;
import lombok.Builder;
import lombok.Data;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Data
@Builder
public class ContestLeaderboardResponse {
    private UUID contestId;
    private List<ProblemHeader> problems;
    private List<Row> rows;

    @Data
    @Builder
    public static class ProblemHeader {
        private UUID problemId;
        private String title;
        private String slug;
        private Integer orderIndex;
    }

    @Data
    @Builder
    public static class Row {
        private Integer rank;
        private Integer contestantId;
        private UUID userId;
        private String username;
        private String fullName;
        private Integer solvedCount;
        private Integer totalFailedAttempts;
        private Instant latestAcceptedAt;
        private List<Cell> cells;
    }

    @Data
    @Builder
    public static class Cell {
        private UUID problemId;
        private ContestantProblemResult.CellStatus status;
        private Integer attempts;
        private Integer failedAttempts;
        private Instant acceptedAt;
        private UUID lastSubmissionId;
    }
}
