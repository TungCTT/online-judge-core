package com.caotung.judge.modules.contest.dto;


import com.caotung.judge.modules.contest.entity.Contestant;
import lombok.*;

@Getter
@Setter
@Builder
public class ContestJoinResponse {
    private String contestCode;
    private Integer position;

    public static ContestJoinResponse from(Contestant contestant) {
        return ContestJoinResponse.builder()
                .position(contestant.getPosition())
                .contestCode(contestant.getContest().getContestCode())
                .build();
    }
}
