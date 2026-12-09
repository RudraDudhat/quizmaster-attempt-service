package com.quizmaster.attempt.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * How students did on one question of a quiz, across all submitted attempts.
 * Essay answers still waiting for manual grading are reported separately in
 * pendingCount and are left out of totalAnswers and accuracyRate.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class QuestionStatResponse {
    private String questionUuid;
    private String questionText;
    private String questionType;
    /** correctCount + wrongCount + skippedCount. */
    private long totalAnswers;
    private long correctCount;
    private long wrongCount;
    private long skippedCount;
    private long pendingCount;
    /** Correct answers as a percentage of totalAnswers (0-100, two decimals). */
    private BigDecimal accuracyRate;
    private Double averageTimeSeconds;
}
