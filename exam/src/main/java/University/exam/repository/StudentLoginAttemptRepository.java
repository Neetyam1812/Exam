package University.exam.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import University.exam.Entity.StudentLoginAttempt;
import java.util.List;

public interface StudentLoginAttemptRepository extends JpaRepository<StudentLoginAttempt, Long> {
    List<StudentLoginAttempt> findByStudentId(String studentId);
    List<StudentLoginAttempt> findByResult(String result);
    List<StudentLoginAttempt> findByResultOrderByAttemptTimeDesc(String result);
    List<StudentLoginAttempt> findByStudentIdOrderByAttemptTimeDesc(String studentId);
    long countByStudentIdAndResult(String studentId, String result);
}
