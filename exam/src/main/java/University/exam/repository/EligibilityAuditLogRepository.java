package University.exam.repository;

import University.exam.Entity.EligibilityAuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EligibilityAuditLogRepository extends JpaRepository<EligibilityAuditLog, Long> {

    List<EligibilityAuditLog> findByExamIdOrderByUploadDateDesc(Long examId);

    List<EligibilityAuditLog> findByExamIdAndExamTypeOrderByUploadDateDesc(Long examId, String examType);

    List<EligibilityAuditLog> findAllByOrderByUploadDateDesc();
}
