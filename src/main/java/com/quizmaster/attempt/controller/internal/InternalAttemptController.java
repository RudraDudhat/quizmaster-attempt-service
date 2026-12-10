package com.quizmaster.attempt.controller.internal;

import com.quizmaster.attempt.dto.response.AttemptReviewResponse;
import com.quizmaster.attempt.event.GradingJob;
import com.quizmaster.attempt.repository.QuizAttemptRepository;
import com.quizmaster.attempt.service.AttemptService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * INTERNAL service-to-service API. Consumed by grading-service for the admin
 * essay-regrade flow, which needs the attempt's current answers (with their
 * already-computed marks) plus the quiz snapshot to recompute totals. NOT
 * gateway-routed — trusted network only.
 */
@RestController
@RequestMapping("/api/internal")
@RequiredArgsConstructor
public class InternalAttemptController {

    private final AttemptService attemptService;
    private final QuizAttemptRepository attemptRepository;

    /** Whether the student has a quiz in progress. ai-service pauses study chat while one is. */
    @GetMapping("/attempts/active")
    public ResponseEntity<java.util.Map<String, Object>> hasActiveAttempt(@RequestParam("studentUserId") Long studentUserId) {
        return ResponseEntity.ok(java.util.Map.of("active",
                attemptRepository.hasActiveAttempt(studentUserId, java.time.Instant.now())));
    }

    @GetMapping("/attempts/{attemptUuid}/grading-job")
    public ResponseEntity<GradingJob> getGradingJob(@PathVariable String attemptUuid) {
        return ResponseEntity.ok(attemptService.getGradingJob(attemptUuid));
    }

    /**
     * The student's own review of a submitted, fully graded attempt — the
     * same data and checks as GET /student/attempts/{id}/review. Used by
     * ai-service, so AI help can never be used on a quiz still in progress.
     */
    @GetMapping("/attempts/{attemptUuid}/review")
    public ResponseEntity<AttemptReviewResponse> getStudentReview(@PathVariable String attemptUuid,
                                                                  @RequestParam("studentUserId") Long studentUserId) {
        return ResponseEntity.ok(attemptService.getAttemptReview(attemptUuid, studentUserId));
    }
}
