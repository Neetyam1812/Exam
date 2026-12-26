package University.exam.repository;

import University.exam.Entity.ExamViolation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ExamViolationRepository extends JpaRepository<ExamViolation, Long> {
    List<ExamViolation> findByStudentId(String studentId);
    List<ExamViolation> findByStudentIdOrderByTimeDesc(String studentId);
    long countByStudentIdAndEventType(String studentId, String eventType);
}
