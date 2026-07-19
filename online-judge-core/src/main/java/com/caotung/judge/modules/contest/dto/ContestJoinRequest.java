package com.caotung.judge.modules.contest.dto;


import lombok.Getter;
import lombok.Setter;

import java.util.UUID;

@Getter
@Setter
public class ContestJoinRequest {
    private String contestCode;
    private UUID userId;
}
