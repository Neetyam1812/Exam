package University.exam.controller;

import University.exam.Entity.Exam;
import University.exam.Entity.ExamAttempt;
import University.exam.Entity.Paper;
import University.exam.Entity.Result;
import University.exam.Entity.Student;
import University.exam.Entity.StudentActiveSession;
import University.exam.Entity.StudentLoginAttempt;
import University.exam.Entity.Submission;
import University.exam.repository.ExamAttemptRepository;
import University.exam.repository.ExamEligibleStudentRepository;
import University.exam.repository.ExamRepository;
import University.exam.repository.PaperRepository;
import University.exam.repository.QuestionRepository;
import University.exam.repository.ResultRepository;
import University.exam.repository.StudentActiveSessionRepository;
import University.exam.repository.StudentLoginAttemptRepository;
import University.exam.repository.StudentRepository;
import University.exam.repository.SubmissionRepository;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Controller
@RequestMapping("/student")
public class StudentDashboardController {

    private final StudentRepository studentRepository;
    private final PaperRepository paperRepository;
    private final ExamRepository examRepository;
    private final QuestionRepository questionRepository;
    private final ExamEligibleStudentRepository examEligibleStudentRepository;
    private final SubmissionRepository submissionRepository;
    private final ExamAttemptRepository examAttemptRepository;
    private final ResultRepository resultRepository;
    private final StudentActiveSessionRepository studentActiveSessionRepository;
    private final StudentLoginAttemptRepository studentLoginAttemptRepository;

    public StudentDashboardController(
            StudentRepository studentRepository,
            PaperRepository paperRepository,
            ExamRepository examRepository,
            QuestionRepository questionRepository,
            ExamEligibleStudentRepository examEligibleStudentRepository,
            SubmissionRepository submissionRepository,
            ExamAttemptRepository examAttemptRepository,
            ResultRepository resultRepository,
            StudentActiveSessionRepository studentActiveSessionRepository,
            StudentLoginAttemptRepository studentLoginAttemptRepository) {
        this.studentRepository = studentRepository;
        this.paperRepository = paperRepository;
        this.examRepository = examRepository;
        this.questionRepository = questionRepository;
        this.examEligibleStudentRepository = examEligibleStudentRepository;
        this.submissionRepository = submissionRepository;
        this.examAttemptRepository = examAttemptRepository;
        this.resultRepository = resultRepository;
        this.studentActiveSessionRepository = studentActiveSessionRepository;
        this.studentLoginAttemptRepository = studentLoginAttemptRepository;
    }

    private Student getLoggedInStudent(HttpSession session) {
        if (session == null) {
            return null;
        }
        String enrollmentNo = (String) session.getAttribute("loggedInStudent");
        if (enrollmentNo == null || enrollmentNo.isBlank()) {
            return null;
        }
        return studentRepository.findByEnrollmentNo(enrollmentNo.trim()).orElse(null);
    }

    private void addStudentAttributes(Student student, Model model, String activeMenu) {
        model.addAttribute("student", student);
        model.addAttribute("studentName", student.getStudentName() != null && !student.getStudentName().isBlank()
                ? student.getStudentName() : student.getEnrollmentNo());
        model.addAttribute("enrollmentNo", student.getEnrollmentNo());
        model.addAttribute("logoUrl", "/images/logo.png");
        model.addAttribute("activeMenu", activeMenu);
    }

    private List<Map<String, Object>> buildExamItems(Student student) {
        String enrollmentNo = student.getEnrollmentNo();
        String studentSem = student.getSemester();

        Map<Long, Submission> submissionByPaperId = new HashMap<>();
        List<Submission> submissions = submissionRepository.findByStudentEnrollmentNo(enrollmentNo);
        if (submissions != null) {
            for (Submission s : submissions) {
                if (s.getPaper() != null && s.getPaper().getId() != null) {
                    submissionByPaperId.put(s.getPaper().getId(), s);
                }
            }
        }

        Map<Long, ExamAttempt> attemptByExamId = new HashMap<>();
        List<ExamAttempt> attempts = examAttemptRepository.findByStudentEnrollmentNo(enrollmentNo);
        if (attempts != null) {
            for (ExamAttempt a : attempts) {
                if (a.getExam() != null && a.getExam().getId() != null) {
                    attemptByExamId.put(a.getExam().getId(), a);
                }
            }
        }

        List<Map<String, Object>> items = new ArrayList<>();

        List<Paper> papers = paperRepository.findAll();
        if (papers != null) {
            papers.sort((p1, p2) -> Long.compare(p2.getId() != null ? p2.getId() : 0L, p1.getId() != null ? p1.getId() : 0L));
            for (Paper p : papers) {
                if (p.getId() == null || !Student.matchesSemester(studentSem, p.getSemester())) {
                    continue;
                }
                List<?> qs = questionRepository.findByPaperId(p.getId());
                if (qs == null || qs.isEmpty()) {
                    continue;
                }
                long eligCount = examEligibleStudentRepository.countByExamIdAndExamType(p.getId(), "PAPER");
                boolean eligible = (eligCount == 0)
                        || examEligibleStudentRepository.existsByExamIdAndExamTypeAndEnrollmentNo(p.getId(), "PAPER", enrollmentNo);
                if (!eligible) {
                    continue;
                }

                Submission sub = submissionByPaperId.get(p.getId());
                String examStatus = p.getExamStatus() != null ? p.getExamStatus() : "DRAFT";
                String attemptStatus = (sub != null && sub.getStatus() != null) ? sub.getStatus() : "Not Started";
                boolean canStart = ("ACTIVE".equalsIgnoreCase(examStatus) || "PUBLISHED".equalsIgnoreCase(examStatus))
                        && "Not Started".equals(attemptStatus);
                boolean isOngoing = "Ongoing".equalsIgnoreCase(attemptStatus);

                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", p.getId());
                item.put("type", "PAPER");
                item.put("title", p.getSubject() != null ? p.getSubject() : "Question Paper");
                item.put("subtitle", p.getCourse() != null ? p.getCourse() : "Theory Examination");
                item.put("semester", p.getSemester());
                item.put("duration", p.getExamDuration() != null ? p.getExamDuration() : 120);
                item.put("totalMarks", p.getTotalMarks() != null ? p.getTotalMarks() : 100.0);
                item.put("examDate", p.getExamDate());
                item.put("examStatus", examStatus);
                item.put("attemptStatus", attemptStatus);
                item.put("canStart", canStart);
                item.put("isOngoing", isOngoing);
                item.put("actionUrl", isOngoing ? "/student/exam/resume" : "/student/exam/paper-rules/" + p.getId());
                items.add(item);
            }
        }

        List<Exam> exams = examRepository.findAll();
        if (exams != null) {
            exams.sort((e1, e2) -> Long.compare(e2.getId() != null ? e2.getId() : 0L, e1.getId() != null ? e1.getId() : 0L));
            for (Exam e : exams) {
                if (e.getId() == null || !Student.matchesSemester(studentSem, e.getSemester())) {
                    continue;
                }
                List<?> qs = questionRepository.findByExamId(e.getId());
                if (qs == null || qs.isEmpty()) {
                    continue;
                }
                long eligCount = examEligibleStudentRepository.countByExamIdAndExamType(e.getId(), "EXAM");
                boolean eligible = (eligCount == 0)
                        || examEligibleStudentRepository.existsByExamIdAndExamTypeAndEnrollmentNo(e.getId(), "EXAM", enrollmentNo);
                if (!eligible) {
                    continue;
                }

                ExamAttempt att = attemptByExamId.get(e.getId());
                String examStatus = e.getExamStatus() != null ? e.getExamStatus() : "DRAFT";
                String attemptStatus = (att != null && att.getStatus() != null) ? att.getStatus() : "Not Started";
                boolean canStart = ("ACTIVE".equalsIgnoreCase(examStatus) || "PUBLISHED".equalsIgnoreCase(examStatus))
                        && "Not Started".equals(attemptStatus);
                boolean isOngoing = "Ongoing".equalsIgnoreCase(attemptStatus);

                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", e.getId());
                item.put("type", "EXAM");
                item.put("title", e.getExamName() != null ? e.getExamName() : (e.getSubject() != null ? e.getSubject() : "Exam"));
                item.put("subtitle", e.getSubject() != null ? e.getSubject() : "Examination");
                item.put("semester", e.getSemester());
                item.put("duration", e.getExamDuration() != null ? e.getExamDuration() : 60);
                item.put("totalMarks", e.getTotalMarks() != null ? e.getTotalMarks() : 100.0);
                item.put("examDate", null);
                item.put("examStatus", examStatus);
                item.put("attemptStatus", attemptStatus);
                item.put("canStart", canStart);
                item.put("isOngoing", isOngoing);
                item.put("actionUrl", isOngoing ? "/student/exam/resume" : "/student/exam/rules/" + e.getId());
                items.add(item);
            }
        }

        return items;
    }

    @GetMapping("/dashboard")
    public String dashboard(
            @RequestParam(value = "error", required = false) String error,
            HttpSession session,
            Model model) {
        Student student = getLoggedInStudent(session);
        if (student == null) {
            return "redirect:/";
        }
        addStudentAttributes(student, model, "dashboard");

        List<Map<String, Object>> examItems = buildExamItems(student);
        List<Result> results = resultRepository.findByEnrollmentNoOrderByEvaluatedAtDesc(student.getEnrollmentNo());
        if (results == null) {
            results = Collections.emptyList();
        }

        long availableCount = 0;
        long ongoingCount = 0;
        long completedCount = 0;
        Map<String, Object> ongoingExam = null;

        for (Map<String, Object> item : examItems) {
            String attStatus = String.valueOf(item.get("attemptStatus"));
            if (Boolean.TRUE.equals(item.get("isOngoing"))) {
                ongoingCount++;
                if (ongoingExam == null) {
                    ongoingExam = item;
                }
            } else if ("Submitted".equalsIgnoreCase(attStatus) || "Evaluated".equalsIgnoreCase(attStatus) || "Terminated".equalsIgnoreCase(attStatus)) {
                completedCount++;
            } else if (Boolean.TRUE.equals(item.get("canStart"))) {
                availableCount++;
            }
        }

        List<Result> recentResults = results.size() > 5 ? results.subList(0, 5) : results;
        List<Map<String, Object>> featuredExams = examItems.size() > 6 ? examItems.subList(0, 6) : examItems;

        model.addAttribute("availableCount", availableCount);
        model.addAttribute("ongoingCount", ongoingCount);
        model.addAttribute("completedCount", completedCount);
        model.addAttribute("resultsCount", results.size());
        model.addAttribute("ongoingExam", ongoingExam);
        model.addAttribute("examsList", featuredExams);
        model.addAttribute("totalExamsCount", examItems.size());
        model.addAttribute("recentResults", recentResults);
        if (error != null && !error.isBlank()) {
            model.addAttribute("errorMessage", error);
        }

        return "student/dashboard";
    }

    @GetMapping("/exams")
    public String myExams(HttpSession session, Model model) {
        Student student = getLoggedInStudent(session);
        if (student == null) {
            return "redirect:/";
        }
        addStudentAttributes(student, model, "exams");

        List<Map<String, Object>> examItems = buildExamItems(student);
        model.addAttribute("examsList", examItems);
        return "student/my_exams";
    }

    @GetMapping("/results")
    public String myResults(HttpSession session, Model model) {
        Student student = getLoggedInStudent(session);
        if (student == null) {
            return "redirect:/";
        }
        addStudentAttributes(student, model, "results");

        List<Result> results = resultRepository.findByEnrollmentNoOrderByEvaluatedAtDesc(student.getEnrollmentNo());
        if (results == null) {
            results = Collections.emptyList();
        }

        DateTimeFormatter dateFmt = DateTimeFormatter.ofPattern("dd MMM yyyy");
        List<Map<String, Object>> resultRows = new ArrayList<>();
        long passedCount = 0;
        long failedCount = 0;
        long otherCount = 0;
        for (Result r : results) {
            String st = r.getResultStatus();
            if ("PASSED".equalsIgnoreCase(st) || "PASS".equalsIgnoreCase(st)) {
                passedCount++;
            } else if ("FAILED".equalsIgnoreCase(st) || "FAIL".equalsIgnoreCase(st)) {
                failedCount++;
            } else {
                otherCount++;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("subjectName", r.getSubjectName());
            row.put("examName", r.getExamName());
            row.put("obtainedMarks", r.getObtainedMarks());
            row.put("totalMarks", r.getTotalMarks());
            row.put("resultStatus", r.getResultStatus());
            row.put("terminationReason", r.getTerminationReason());
            row.put("evaluatedDateStr", r.getEvaluatedAt() != null ? r.getEvaluatedAt().format(dateFmt) : "-");
            resultRows.add(row);
        }

        model.addAttribute("results", resultRows);
        model.addAttribute("passedCount", passedCount);
        model.addAttribute("failedCount", failedCount);
        model.addAttribute("otherCount", otherCount);
        return "student/my_results";
    }

    @GetMapping("/profile")
    public String profile(HttpSession session, Model model) {
        Student student = getLoggedInStudent(session);
        if (student == null) {
            return "redirect:/";
        }
        addStudentAttributes(student, model, "profile");

        StudentActiveSession activeSession = studentActiveSessionRepository
                .findByStudentIdAndStatus(student.getEnrollmentNo(), "ACTIVE")
                .orElse(null);

        List<StudentLoginAttempt> allAttempts = studentLoginAttemptRepository
                .findByStudentIdOrderByAttemptTimeDesc(student.getEnrollmentNo());
        List<StudentLoginAttempt> recentAttempts = Collections.emptyList();
        if (allAttempts != null) {
            recentAttempts = allAttempts.size() > 10 ? allAttempts.subList(0, 10) : allAttempts;
        }

        DateTimeFormatter dateTimeFmt = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a");
        model.addAttribute("activeSession", activeSession);
        model.addAttribute("activeSessionLoginStr", (activeSession != null && activeSession.getLoginTime() != null)
                ? activeSession.getLoginTime().format(dateTimeFmt) : "-");

        List<Map<String, Object>> attemptRows = new ArrayList<>();
        for (StudentLoginAttempt att : recentAttempts) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("attemptTimeStr", att.getAttemptTime() != null ? att.getAttemptTime().format(dateTimeFmt) : "-");
            row.put("deviceInfo", att.getDeviceInfo());
            row.put("browserInfo", att.getBrowserInfo());
            row.put("ipAddress", att.getIpAddress());
            row.put("result", att.getResult());
            attemptRows.add(row);
        }
        model.addAttribute("recentAttempts", attemptRows);
        return "student/profile";
    }
}
