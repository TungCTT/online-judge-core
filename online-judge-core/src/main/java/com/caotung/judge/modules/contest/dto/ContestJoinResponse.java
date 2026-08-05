package com.caotung.judge.modules.contest.dto;


import com.caotung.judge.modules.contest.entity.Contestant;
import lombok.*;

import java.util.UUID;

@Getter
@Setter
@Builder
public class ContestJoinResponse {
    private UUID contestId;
    private String contestCode;
    private Integer position;

    public static ContestJoinResponse from(Contestant contestant) {
        return ContestJoinResponse.builder()
                .contestId(contestant.getContest().getId())
                .position(contestant.getPosition())
                .contestCode(contestant.getContest().getContestCode())
                .build();
    }
}
