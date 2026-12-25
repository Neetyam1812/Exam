package University.exam.security;

import University.exam.Entity.ExamAttempt;
import University.exam.Entity.Question;
import University.exam.Entity.Student;
import University.exam.Entity.Submission;
import java.util.Map;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Shared checks. Controllers must run these before making any persistent changes. */
public final class ExamAccess {
    private ExamAccess() {}

    public static Long id(Map<String, Object> payload, String key, boolean required) {
        Object value = payload.get(key);
        if (value == null) {
            if (required) throw badRequest("Missing " + key);
            return null;
        }
        try {
            long result = Long.parseLong(value.toString());
            if (result <= 0) throw new NumberFormatException();
            return result;
        } catch (NumberFormatException ex) {
            throw badRequest("Invalid " + key);
        }
    }

    public static Integer nonNegativeInt(Map<String, Object> payload, String key) {
        Object value = payload.get(key);
        if (value == null) return null;
        try {
            int result = Integer.parseInt(value.toString());
            if (result < 0) throw new NumberFormatException();
            return result;
        } catch (NumberFormatException ex) {
            throw badRequest("Invalid " + key);
        }
    }

    public static void singleTarget(Long attemptId, Long submissionId) {
        if ((attemptId == null) == (submissionId == null)
                || (attemptId != null && attemptId <= 0)
                || (submissionId != null && submissionId <= 0)) {
            throw badRequest("Provide exactly one valid attemptId or submissionId");
        }
    }

    public static void owner(Student student, String enrollmentNo) {
        if (enrollmentNo == null || student == null
                || !enrollmentNo.equals(student.getEnrollmentNo())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied");
        }
    }

    public static void writable(String status) {
        if (!"Ongoing".equals(status)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This exam is no longer writable");
        }
    }

    public static void question(Question question, ExamAttempt attempt) {
        if (question == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Question not found");
        if (question.getExam() == null || attempt.getExam() == null
                || question.getExam().getId() == null
                || !Objects.equals(question.getExam().getId(), attempt.getExam().getId())) {
            throw badRequest("Question does not belong to this exam");
        }
    }

    public static void question(Question question, Submission submission) {
        if (question == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Question not found");
        if (question.getPaper() == null || submission.getPaper() == null
                || question.getPaper().getId() == null
                || !Objects.equals(question.getPaper().getId(), submission.getPaper().getId())) {
            throw badRequest("Question does not belong to this paper");
        }
    }

    public static boolean samePaperOrExam(Question left, Question right) {
        if (left.getPaper() != null) {
            return right.getPaper() != null && left.getPaper().getId() != null
                    && Objects.equals(left.getPaper().getId(), right.getPaper().getId());
        }
        return left.getExam() != null && right.getExam() != null && left.getExam().getId() != null
                && Objects.equals(left.getExam().getId(), right.getExam().getId());
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
