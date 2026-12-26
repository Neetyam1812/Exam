package University.exam.repository;

import University.exam.Entity.ExamEligibleStudent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

public interface ExamEligibleStudentRepository extends JpaRepository<ExamEligibleStudent, Long> {

    boolean existsByExamIdAndEnrollmentNo(Long examId, String enrollmentNo);

    boolean existsByExamIdAndExamTypeAndEnrollmentNo(Long examId, String examType, String enrollmentNo);

    List<ExamEligibleStudent> findByExamId(Long examId);

    List<ExamEligibleStudent> findByExamIdAndExamType(Long examId, String examType);

    List<ExamEligibleStudent> findByExamIdOrderByStudentNameAsc(Long examId);

    List<ExamEligibleStudent> findByExamIdAndExamTypeOrderByStudentNameAsc(Long examId, String examType);

    long countByExamId(Long examId);

    long countByExamIdAndExamType(Long examId, String examType);

    Optional<ExamEligibleStudent> findByExamIdAndEnrollmentNo(Long examId, String enrollmentNo);

    @Transactional
    void deleteByExamIdAndEnrollmentNo(Long examId, String enrollmentNo);

    @Transactional
    void deleteByExamIdAndExamTypeAndEnrollmentNo(Long examId, String examType, String enrollmentNo);

    @Transactional
    void deleteByExamId(Long examId);

    @Transactional
    void deleteByExamIdAndExamType(Long examId, String examType);

    List<ExamEligibleStudent> findAllByOrderByImportedAtDesc();

    boolean existsByEnrollmentNo(String enrollmentNo);
}
