package com.quizmaster.attempt.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Ranking of a quiz by each student's best fully graded attempt:
 * highest percentage first, then less time taken, then earlier submit.
 * Students with the same percentage and time share a rank.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class LeaderboardResponse {
    private String quizUuid;
    private String quizTitle;
    private Integer totalParticipants;
    private List<Entry> entries;
    /** Student view only: the viewer's own row, even when outside the top list. */
    private Entry you;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class Entry {
        private Integer rank;
        private String studentName;
        private String studentUuid;
        private String profilePictureUrl;
        private BigDecimal percentage;
        private BigDecimal marksObtained;
        private BigDecimal totalMarksPossible;
        private Long timeTakenSeconds;
        private Boolean isPassed;
        private Integer attemptsCount;
        private Instant submittedAt;
        private String attemptUuid;
        private Boolean isYou;
        /** Admin view only. */
        private String studentEmail;
        private Boolean flagged;
    }
}
