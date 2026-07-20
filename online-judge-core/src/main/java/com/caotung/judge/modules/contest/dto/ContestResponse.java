package com.caotung.judge.modules.contest.dto;

import com.caotung.judge.common.enums.ContestStatus;
import com.caotung.judge.modules.contest.entity.Contest;
import com.caotung.judge.modules.contest.entity.ContestProblem;
import lombok.Builder;
import lombok.Data;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Data
@Builder
public class ContestResponse {
    private UUID id;
    private String name;
    private String description;
    private Instant startTime;
    private Instant endTime;
    private Integer duration;
    private ContestStatus status;
    private UUID creatorId;
    private List<ContestProblemResponse> problems;

    public static ContestResponse from(Contest contest) {
        return ContestResponse.builder()
                .id(contest.getId())
                .name(contest.getName())
                .description(contest.getDescription())
                .startTime(contest.getStartTime())
                .endTime(contest.getEndTime())
                .duration(contest.getDuration())
                .status(contest.getStatus())
                .creatorId(contest.getCreator() != null ? contest.getCreator().getId() : null)
                .problems(contest.getContestProblems().stream()
                        .map(ContestProblemResponse::from)
                        .toList())
                .build();
    }

    @Data
    @Builder
    public static class ContestProblemResponse {
        private Long id;
        private UUID problemId;
        private String title;
        private String slug;
        private Integer orderIndex;
        private Double score;

        public static ContestProblemResponse from(ContestProblem contestProblem) {
            return ContestProblemResponse.builder()
                    .id(contestProblem.getId())
                    .problemId(contestProblem.getProblem().getId())
                    .title(contestProblem.getProblem().getTitle())
                    .slug(contestProblem.getProblem().getSlug())
                    .orderIndex(contestProblem.getOrderIndex())
                    .score(contestProblem.getScore())
                    .build();
        }
    }
}
