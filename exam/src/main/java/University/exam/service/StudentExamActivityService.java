package University.exam.service;

import University.exam.Entity.Student;
import University.exam.Entity.StudentExamActivity;
import University.exam.repository.StudentExamActivityRepository;
import University.exam.repository.StudentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class StudentExamActivityService {

    private final StudentExamActivityRepository studentExamActivityRepository;
    private final StudentRepository studentRepository;

    public StudentExamActivityService(
            StudentExamActivityRepository studentExamActivityRepository,
            StudentRepository studentRepository) {
        this.studentExamActivityRepository = studentExamActivityRepository;
        this.studentRepository = studentRepository;
    }

    @Transactional
    public void updateActivity(String enrollmentNo, Long examId, String currentSection, Integer currentQuestionNo, String timeRemaining, String status) {
        if (enrollmentNo == null) {
            return;
        }

        Student student = studentRepository.findByEnrollmentNo(enrollmentNo).orElse(null);
        if (student == null) {
            return;
        }

        StudentExamActivity activity = studentExamActivityRepository.findByStudentId(student.getId())
                .orElseGet(() -> {
                    StudentExamActivity newActivity = new StudentExamActivity();
                    newActivity.setStudent(student);
                    return newActivity;
                });

        if (examId != null) {
            activity.setExamId(examId);
        }
        if (currentSection != null) {
            activity.setCurrentSection(currentSection);
        }
        if (currentQuestionNo != null) {
            activity.setCurrentQuestionNo(currentQuestionNo);
        }
        if (timeRemaining != null) {
            activity.setTimeRemaining(timeRemaining);
        }

        // Handle status transitions securely
        // Once status is Submitted or Terminated, do not revert to Active unless a new exam is started
        String currentStatus = activity.getStatus();
        boolean isFinalStatus = "Submitted".equalsIgnoreCase(currentStatus) || "Terminated".equalsIgnoreCase(currentStatus);
        if (status != null) {
            if ("LoggedInNotStarted".equalsIgnoreCase(status)) {
                // Do not downgrade Active/Submitted/Terminated
                if (currentStatus == null || "LoggedInNotStarted".equalsIgnoreCase(currentStatus)) {
                    activity.setStatus("LoggedInNotStarted");
                }
            } else if (!isFinalStatus || "Submitted".equalsIgnoreCase(status) || "Terminated".equalsIgnoreCase(status)) {
                activity.setStatus(status);
            }
        } else {
            // Default to Active if not specified and not already Submitted/Terminated or LoggedInNotStarted
            if (currentStatus == null || (!isFinalStatus && !"LoggedInNotStarted".equalsIgnoreCase(currentStatus))) {
                activity.setStatus("Active");
            }
        }

        activity.setLastActivityTime(LocalDateTime.now());
        activity.setUpdatedAt(LocalDateTime.now());

        studentExamActivityRepository.save(activity);
    }

    @Transactional(readOnly = true)
    public List<StudentExamActivity> getAllActivities() {
        List<StudentExamActivity> activities = studentExamActivityRepository.findAll();
        LocalDateTime now = LocalDateTime.now();
        List<StudentExamActivity> copies = new java.util.ArrayList<>(activities.size());

        // Dynamically compute "Inactive" status on detached copies instead of mutating managed entities
        for (StudentExamActivity activity : activities) {
            StudentExamActivity copy = new StudentExamActivity();
            copy.setId(activity.getId());
            copy.setStudent(activity.getStudent());
            copy.setExamId(activity.getExamId());
            copy.setCurrentSection(activity.getCurrentSection());
            copy.setCurrentQuestionNo(activity.getCurrentQuestionNo());
            copy.setTimeRemaining(activity.getTimeRemaining());
            copy.setLastActivityTime(activity.getLastActivityTime());
            copy.setUpdatedAt(activity.getUpdatedAt());

            String currentStatus = activity.getStatus();
            if (currentStatus == null || (!"Submitted".equalsIgnoreCase(currentStatus) && !"Terminated".equalsIgnoreCase(currentStatus) && !"LoggedInNotStarted".equalsIgnoreCase(currentStatus))) {
                if (activity.getLastActivityTime() == null || activity.getLastActivityTime().isBefore(now.minusSeconds(60))) {
                    copy.setStatus("Inactive");
                } else {
                    copy.setStatus("Active");
                }
            } else {
                copy.setStatus(currentStatus);
            }
            copies.add(copy);
        }
        return copies;
    }
}
