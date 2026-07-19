package com.caotung.judge.modules.contest.entity;


import com.caotung.judge.common.entity.BaseEntity;
import com.caotung.judge.common.enums.ContestStatus;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "contests")
@Getter @Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class Contest extends BaseEntity {
    private String name;
    private String description;
    private Instant startTime;
    private Instant endTime;
    private Integer duration;
    private String contestCode;
    private Integer participants;
    @Builder.Default
    private Integer currentCount = 0;
    @Enumerated(EnumType.STRING)
    @Builder.Default
    private ContestStatus status = ContestStatus.INACTIVE;
    private boolean isPublic;
    @OneToMany(mappedBy = "contest", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<ContestProblem> contestProblems = new ArrayList<>();
}
