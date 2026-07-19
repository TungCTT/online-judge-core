package com.caotung.judge.modules.contest.service;

import com.caotung.judge.common.enums.ContestStatus;
import com.caotung.judge.modules.contest.repository.ContestRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Service
@RequiredArgsConstructor
public class ContestStatusScheduler {
    private final ContestRepository contestRepository;

    @Scheduled(fixedDelayString = "${contest.status-update-delay-ms:60000}")
    @Transactional
    public void updateContestStatuses() {
        Instant now = Instant.now();

        contestRepository.activateDueContests(
                now,
                ContestStatus.INACTIVE,
                ContestStatus.ACTIVE
        );
        contestRepository.completeEndedContests(
                now,
                ContestStatus.ACTIVE,
                ContestStatus.COMPLETED
        );
    }
}
