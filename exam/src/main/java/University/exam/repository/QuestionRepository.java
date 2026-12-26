package University.exam.repository;

import University.exam.Entity.Question;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public interface QuestionRepository extends JpaRepository<Question, Long> {
    List<Question> findByExamId(Long examId);
    List<Question> findByPaperId(Long paperId);
    List<Question> findByPairId(String pairId);
    List<Question> findByPairIdAndPaperId(String pairId, Long paperId);
    List<Question> findByPairIdAndExamId(String pairId, Long examId);
    @Transactional
    void deleteByPaperId(Long paperId);
}
