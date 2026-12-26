package University.exam.service;

import University.exam.Entity.Result;
import University.exam.repository.ResultRepository;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class ResultService {

    private final ResultRepository resultRepository;

    public ResultService(ResultRepository resultRepository) {
        this.resultRepository = resultRepository;
    }

    public List<Result> getFilteredResults(Long adminId, String division, String semester, String subjectName, String status) {
        String cleanSubject = subjectName != null ? subjectName.trim() : "";
        String cleanSemester = semester != null ? semester.trim() : "";
        String cleanDivision = division != null ? division.trim() : "";
        String cleanStatus = status != null ? status.trim() : "";

        if (cleanSubject.isEmpty() || cleanSemester.isEmpty()) {
            // Require at least subject and semester to be selected
            return java.util.Collections.emptyList();
        }
        
        List<Result> results;
        if (!cleanDivision.isEmpty()) {
            results = resultRepository.findByAdminIdAndSubjectAndSemesterAndDivision(adminId, cleanSubject, cleanSemester, cleanDivision);
        } else {
            results = resultRepository.findByAdminIdAndSubjectAndSemester(adminId, cleanSubject, cleanSemester);
        }

        if (!cleanStatus.isEmpty() && !"all".equalsIgnoreCase(cleanStatus)) {
            List<Result> filtered = new java.util.ArrayList<>();
            for (Result r : results) {
                if (cleanStatus.equalsIgnoreCase(r.getResultStatus())) {
                    filtered.add(r);
                }
            }
            return filtered;
        }

        return results;
    }

    public List<String> getDistinctSubjects(Long adminId) {
        return resultRepository.findDistinctSubjectNamesByAdminId(adminId);
    }

    public List<String> getDistinctSemesters(Long adminId) {
        return resultRepository.findDistinctSemestersByAdminId(adminId);
    }

    public List<String> getDistinctDivisions(Long adminId) {
        return resultRepository.findDistinctDivisionsByAdminId(adminId);
    }
}
