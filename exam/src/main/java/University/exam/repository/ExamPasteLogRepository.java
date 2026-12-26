package University.exam.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import University.exam.Entity.ExamPasteLog;

public interface ExamPasteLogRepository extends JpaRepository<ExamPasteLog, Long> {
}
