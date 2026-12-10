package com.quizmaster.attempt.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/**
 * Per-question timer state. The clock starts the first time the student
 * opens the question and keeps running while they are elsewhere.
 * remainingSeconds is measured on the server so a reload or a wrong
 * device clock cannot give extra time.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class QuestionTimerResponse {
    private UUID quizQuestionUuid;
    /** Null when the question has no time limit. */
    private Integer perQuestionSecs;
    private Instant firstViewedAt;
    private Instant deadlineAt;
    private Long remainingSeconds;
    private Boolean locked;
}
