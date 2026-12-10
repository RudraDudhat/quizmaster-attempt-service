package com.quizmaster.attempt.repository;

import com.quizmaster.attempt.entity.QuizAttempt;
import com.quizmaster.attempt.enums.AttemptStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Attempt persistence.
 *
 * NOTE (microservices): a quiz is referenced by its UUID and a student by
 * their user id — there are no JPA relationships to Quiz/User (they live in
 * other services), so every query filters on {@code quizUuid} /
 * {@code studentUserId} scalar columns, never on a joined entity.
 */
@Repository
public interface QuizAttemptRepository extends JpaRepository<QuizAttempt, Long> {

    Optional<QuizAttempt> findByUuid(UUID uuid);

    List<QuizAttempt> findByQuizUuidAndStatusIn(UUID quizUuid, Collection<AttemptStatus> statuses);

    /** Latest attempts of a quiz — used to read question text from their stored snapshots. */
    List<QuizAttempt> findTop5ByQuizUuidOrderByStartedAtDesc(UUID quizUuid);

    Optional<QuizAttempt> findByUuidAndStudentUserId(UUID uuid, Long studentUserId);

    Page<QuizAttempt> findByStudentUserIdOrderByCreatedAtDesc(Long studentUserId, Pageable pageable);

    @Query("SELECT COUNT(a) FROM QuizAttempt a WHERE a.quizUuid = :quizUuid AND a.studentUserId = :studentUserId AND a.status <> 'INVALIDATED'")
    int countValidAttempts(@Param("quizUuid") UUID quizUuid, @Param("studentUserId") Long studentUserId);

    /**
     * Takes a PostgreSQL advisory lock that is released automatically when the
     * current transaction ends. A second transaction asking for the same key
     * waits here until the first one commits or rolls back.
     */
    @Query(value = "SELECT count(*) FROM (SELECT pg_advisory_xact_lock(:key)) AS l", nativeQuery = true)
    long lockForTransaction(@Param("key") long key);

    @Query("SELECT a FROM QuizAttempt a WHERE a.quizUuid = :quizUuid AND a.studentUserId = :studentUserId AND a.status = 'IN_PROGRESS'")
    Optional<QuizAttempt> findActiveAttempt(@Param("quizUuid") UUID quizUuid, @Param("studentUserId") Long studentUserId);

    @Query("SELECT MAX(a.submittedAt) FROM QuizAttempt a WHERE a.quizUuid = :quizUuid AND a.studentUserId = :studentUserId AND a.status = 'SUBMITTED'")
    Optional<Instant> findLastSubmittedAt(@Param("quizUuid") UUID quizUuid, @Param("studentUserId") Long studentUserId);

    /** Whether the student is taking any quiz right now (used to pause AI study tools). */
    @Query("SELECT COUNT(a) > 0 FROM QuizAttempt a WHERE a.studentUserId = :studentUserId AND a.status = 'IN_PROGRESS' AND (a.deadlineAt IS NULL OR a.deadlineAt > :now)")
    boolean hasActiveAttempt(@Param("studentUserId") Long studentUserId, @Param("now") Instant now);

    @Query("SELECT a FROM QuizAttempt a WHERE a.status = 'IN_PROGRESS' AND a.deadlineAt <= :now")
    List<QuizAttempt> findExpiredAttempts(@Param("now") Instant now);

    /** Admin reset: a student's attempts for one quiz, by their denormalized email. */
    List<QuizAttempt> findByStudentEmailAndQuizUuidAndStatusIn(
            String studentEmail, UUID quizUuid, List<AttemptStatus> statuses);

    /**
     * Attempts that beat the given marks. Attempts with essays still awaiting
     * manual grading are excluded — their score is provisional.
     */
    @Query("""
            SELECT COUNT(a) FROM QuizAttempt a
            WHERE a.quizUuid = :quizUuid
              AND a.status IN ('SUBMITTED','AUTO_SUBMITTED')
              AND a.marksObtained > :marks
              AND NOT EXISTS (
                  SELECT aa.id FROM AttemptAnswer aa
                  WHERE aa.attempt = a
                    AND aa.isCorrect IS NULL
                    AND aa.isSkipped = false
              )
            """)
    int countBetterAttempts(@Param("quizUuid") UUID quizUuid, @Param("marks") java.math.BigDecimal marks);

    /**
     * Recompute rank for every submitted attempt of a quiz using a RANK()
     * window so ties share a rank and earlier attempts get pushed down when a
     * higher-scoring attempt is added later. Scoped by quiz_uuid.
     *
     * Only fully graded attempts are ranked. Attempts with an essay still
     * awaiting manual grading (is_correct IS NULL and not skipped) get a NULL
     * rank and do not push anyone else down; they are ranked once the last
     * essay is graded.
     */
    @Modifying
    @Query(value = """
            UPDATE quiz_attempts qa
            SET "rank" = ranked.new_rank
            FROM (
                SELECT t.id,
                       CASE WHEN t.pending THEN NULL
                            ELSE RANK() OVER (PARTITION BY t.pending
                                              ORDER BY t.marks_obtained DESC)
                       END AS new_rank
                FROM (
                    SELECT q.id,
                           q.marks_obtained,
                           EXISTS (
                               SELECT 1 FROM attempt_answers aa
                               WHERE aa.attempt_id = q.id
                                 AND aa.is_correct IS NULL
                                 AND aa.is_skipped = false
                           ) AS pending
                    FROM quiz_attempts q
                    WHERE q.quiz_uuid = :quizUuid
                      AND q.status IN ('SUBMITTED', 'AUTO_SUBMITTED')
                ) t
            ) AS ranked
            WHERE qa.id = ranked.id
            """, nativeQuery = true)
    void recomputeRanksForQuiz(@Param("quizUuid") UUID quizUuid);

    /** Admin queue: attempts with at least one essay still awaiting grading. */
    @Query("""
            SELECT DISTINCT a FROM QuizAttempt a
            JOIN AttemptAnswer aa ON aa.attempt = a
            WHERE a.status IN ('SUBMITTED', 'AUTO_SUBMITTED')
              AND aa.isCorrect IS NULL
              AND aa.isSkipped = false
            ORDER BY a.submittedAt ASC
            """)
    Page<QuizAttempt> findAttemptsPendingReview(Pageable pageable);
}