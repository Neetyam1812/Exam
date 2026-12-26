package University.exam.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import University.exam.Entity.Student;
import java.util.Optional;

public interface StudentRepository extends JpaRepository<Student, Long> {
    Optional<Student> findByEnrollmentNo(String enrollmentNo);
}
