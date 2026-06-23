package com.caotung.judge.modules.contest.entity;


import com.caotung.judge.common.entity.BaseEntity;
import com.caotung.judge.common.enums.ContestStatus;
import jakarta.persistence.*;
import lombok.*;

import java.util.ArrayList;
import java.util.Date;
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
    private Date startTime;
    private Date endTime;
    private Integer duration;

    @Enumerated(EnumType.STRING)
    @Builder.Default
    private ContestStatus status = ContestStatus.INACTIVE;

    @OneToMany(mappedBy = "contest", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<ContestProblem> contestProblems = new ArrayList<>();
}
