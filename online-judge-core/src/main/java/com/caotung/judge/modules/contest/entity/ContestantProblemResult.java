package com.caotung.judge.modules.contest.entity;

import com.caotung.judge.common.entity.BaseEntity;
import com.caotung.judge.modules.problems.entity.Problem;
import com.caotung.judge.modules.submissions.entity.Submission;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "contestant_problem_results",
        uniqueConstraints = @UniqueConstraint(columnNames = {"contestant_id", "problem_id"})
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ContestantProblemResult extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "contestant_id", nullable = false)
    private Contestant contestant;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "problem_id", nullable = false)
    private Problem problem;

    @Column(nullable = false)
    @Builder.Default
    private boolean solved = false;

    @Column(nullable = false)
    @Builder.Default
    private int failedAttempts = 0;

    private Instant acceptedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private CellStatus cellStatus = CellStatus.NOT_ATTEMPTED;

    private UUID lastSubmissionId;

    public enum CellStatus {
        NOT_ATTEMPTED,
        PASS,
        FAILED,
        PENDING,
        JUDGING
    }

    public int getAttempts() {
        return failedAttempts + (solved ? 1 : 0);
    }

    public void applySubmission(Submission submission, Instant eventTime) {
        lastSubmissionId = submission.getId();

        if (solved) {
            cellStatus = CellStatus.PASS;
            return;
        }

        switch (submission.getStatus()) {
            case PENDING -> cellStatus = CellStatus.PENDING;
            case JUDGING -> cellStatus = CellStatus.JUDGING;
            case ACCEPTED -> {
                solved = true;
                acceptedAt = eventTime;
                cellStatus = CellStatus.PASS;
            }
            case WRONG_ANSWER,
                 TIME_LIMIT_EXCEEDED,
                 MEMORY_LIMIT_EXCEEDED,
                 RUNTIME_ERROR,
                 COMPILE_ERROR -> {
                failedAttempts++;
                cellStatus = CellStatus.FAILED;
            }
            case SYSTEM_ERROR -> cellStatus = CellStatus.FAILED;
        }
    }
}
