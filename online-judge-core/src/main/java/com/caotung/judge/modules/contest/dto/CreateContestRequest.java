package com.caotung.judge.modules.contest.dto;

import lombok.Getter;
import lombok.Setter;

import java.util.List;
import java.util.UUID;

@Getter
@Setter
public class CreateContestRequest {
    private String name;
    private Integer participants;
    private boolean isPublic;
    private String description;
    private String startTime;
    private String endTime;
    private Integer duration;
    private List<UUID> problemIds;
    private List<ContestProblemRequest> problems;

    @Getter
    @Setter
    public static class ContestProblemRequest {
        private UUID problemId;
        private Integer orderIndex;
        private Double score;
    }
}
