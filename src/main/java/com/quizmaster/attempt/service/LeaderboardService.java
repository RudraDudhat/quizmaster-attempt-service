package com.quizmaster.attempt.service;

import com.quizmaster.attempt.client.AuthServiceClient;
import com.quizmaster.attempt.client.QuizServiceClient;
import com.quizmaster.attempt.client.dto.QuizSnapshot;
import com.quizmaster.attempt.dto.response.LeaderboardResponse;
import com.quizmaster.attempt.entity.QuizAttempt;
import com.quizmaster.attempt.enums.AttemptStatus;
import com.quizmaster.attempt.exception.BadRequestException;
import com.quizmaster.attempt.repository.QuizAttemptRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class LeaderboardService {

    private static final int STUDENT_TOP = 10;
    private static final int ADMIN_TOP = 200;

    private final QuizAttemptRepository attemptRepository;
    private final QuizServiceClient quizServiceClient;
    private final AuthServiceClient authServiceClient;

    /** Admin: everyone, with email and the suspicious-activity flag. */
    @Transactional(readOnly = true)
    public LeaderboardResponse forAdmin(String quizUuid) {
        return build(parse(quizUuid), null, ADMIN_TOP, true);
    }

    /**
     * Student: allowed when the quiz has "Show leaderboard" on and the student
     * has a graded attempt of their own. Shows the top 10 plus their own row.
     */
    @Transactional(readOnly = true)
    public LeaderboardResponse forStudent(String quizUuid, Long studentUserId) {
        UUID quiz = parse(quizUuid);
        QuizSnapshot snap;
        try {
            snap = quizServiceClient.getQuizSnapshot(quizUuid);
        } catch (Exception e) {
            throw new BadRequestException("The leaderboard isn't available right now.");
        }
        if (!Boolean.TRUE.equals(snap.getShowLeaderboard())) {
            throw new BadRequestException("This quiz doesn't have a leaderboard.");
        }
        boolean finished = graded(quiz).stream().anyMatch(a -> studentUserId.equals(a.getStudentUserId()));
        if (!finished) {
            throw new BadRequestException("Finish this quiz to see the leaderboard.");
        }
        return build(quiz, studentUserId, STUDENT_TOP, false);
    }

    private LeaderboardResponse build(UUID quizUuid, Long viewerId, int top, boolean admin) {
        List<QuizAttempt> attempts = graded(quizUuid);

        Map<Long, Long> attemptsPerStudent = attempts.stream()
                .collect(Collectors.groupingBy(QuizAttempt::getStudentUserId, Collectors.counting()));

        Comparator<QuizAttempt> order = Comparator
                .comparing((QuizAttempt a) -> nz(a.getPercentage())).reversed()
                .thenComparing(a -> timeTaken(a) == null ? Long.MAX_VALUE : timeTaken(a))
                .thenComparing(a -> a.getSubmittedAt() == null ? Instant.MAX : a.getSubmittedAt());

        // Best attempt per student.
        List<QuizAttempt> best = new ArrayList<>(attempts.stream()
                .collect(Collectors.toMap(QuizAttempt::getStudentUserId, Function.identity(),
                        (x, y) -> order.compare(x, y) <= 0 ? x : y))
                .values());
        best.sort(order);

        Map<Long, AuthServiceClient.UserSummary> users = names(best.stream()
                .map(QuizAttempt::getStudentUserId).collect(Collectors.toList()));

        List<LeaderboardResponse.Entry> all = new ArrayList<>();
        int rank = 0;
        QuizAttempt prev = null;
        for (int i = 0; i < best.size(); i++) {
            QuizAttempt a = best.get(i);
            if (prev == null || nz(prev.getPercentage()).compareTo(nz(a.getPercentage())) != 0
                    || !Objects.equals(timeTaken(prev), timeTaken(a))) {
                rank = i + 1;
            }
            prev = a;
            AuthServiceClient.UserSummary u = users.get(a.getStudentUserId());
            boolean you = viewerId != null && viewerId.equals(a.getStudentUserId());
            all.add(LeaderboardResponse.Entry.builder()
                    .rank(rank)
                    .studentName(displayName(u, a, admin))
                    .studentUuid(u != null ? u.uuid() : null)
                    .profilePictureUrl(u != null ? u.profilePictureUrl() : null)
                    .percentage(a.getPercentage())
                    .marksObtained(a.getMarksObtained())
                    .totalMarksPossible(a.getTotalMarksPossible())
                    .timeTakenSeconds(timeTaken(a))
                    .isPassed(a.getIsPassed())
                    .attemptsCount(attemptsPerStudent.getOrDefault(a.getStudentUserId(), 0L).intValue())
                    .submittedAt(a.getSubmittedAt())
                    .attemptUuid(admin || you ? a.getUuid().toString() : null)
                    .isYou(you ? Boolean.TRUE : null)
                    .studentEmail(admin ? a.getStudentEmail() : null)
                    .flagged(admin ? Boolean.TRUE.equals(a.getIsFlaggedSuspicious()) : null)
                    .build());
        }

        String title = attempts.isEmpty() ? null : attempts.get(0).getQuizTitle();
        return LeaderboardResponse.builder()
                .quizUuid(quizUuid.toString())
                .quizTitle(title)
                .totalParticipants(all.size())
                .entries(all.stream().limit(top).collect(Collectors.toList()))
                .you(viewerId == null ? null
                        : all.stream().filter(e -> Boolean.TRUE.equals(e.getIsYou())).findFirst().orElse(null))
                .build();
    }

    /** Submitted, fully graded attempts (ranked ones); invalidated ones never count. */
    private List<QuizAttempt> graded(UUID quizUuid) {
        return attemptRepository.findByQuizUuidAndStatusIn(quizUuid,
                        List.of(AttemptStatus.SUBMITTED, AttemptStatus.AUTO_SUBMITTED)).stream()
                .filter(a -> a.getPercentage() != null && a.getRank() != null)
                .collect(Collectors.toList());
    }

    private Map<Long, AuthServiceClient.UserSummary> names(List<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        try {
            return authServiceClient.getUsersByIds(ids).stream()
                    .collect(Collectors.toMap(AuthServiceClient.UserSummary::id, Function.identity(), (x, y) -> x));
        } catch (Exception e) {
            log.warn("Could not load student names for leaderboard: {}", e.getMessage());
            return Map.of();
        }
    }

    private static String displayName(AuthServiceClient.UserSummary u, QuizAttempt a, boolean admin) {
        if (u != null && u.fullName() != null && !u.fullName().isBlank()) return u.fullName();
        if (u != null && u.displayName() != null && !u.displayName().isBlank()) return u.displayName();
        String email = a.getStudentEmail();
        if (admin && email != null) return email;
        return "Student";
    }

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    private static Long timeTaken(QuizAttempt a) {
        if (a.getStartedAt() == null || a.getSubmittedAt() == null) return null;
        return Duration.between(a.getStartedAt(), a.getSubmittedAt()).getSeconds();
    }

    private static UUID parse(String raw) {
        try {
            return UUID.fromString(raw);
        } catch (Exception e) {
            throw new BadRequestException("Invalid quizUuid");
        }
    }
}
