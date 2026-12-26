package University.exam.repository;

import University.exam.Entity.Feedback;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface FeedbackRepository extends JpaRepository<Feedback, Long> {
    Optional<Feedback> findByStudentEnrollmentNoAndExamIdAndExamType(String enrollmentNo, Long examId, String examType);
}
