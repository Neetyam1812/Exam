package University.exam.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class LoginController {

    private final University.exam.repository.PaperRepository paperRepository;
    private final University.exam.repository.StudentRepository studentRepository;
    private final University.exam.repository.ExamRepository examRepository;
    private final University.exam.repository.StudentActiveSessionRepository studentActiveSessionRepository;
    private final University.exam.repository.AdminRepository adminRepository;
    private final University.exam.repository.QuestionRepository questionRepository;
    private final University.exam.repository.ExamAttemptRepository examAttemptRepository;
    private final University.exam.repository.SubmissionRepository submissionRepository;
    private final University.exam.repository.StudentLoginAttemptRepository studentLoginAttemptRepository;
    private final University.exam.repository.ExamEligibleStudentRepository examEligibleStudentRepository;

    public LoginController(
            University.exam.repository.PaperRepository paperRepository,
            University.exam.repository.StudentRepository studentRepository,
            University.exam.repository.ExamRepository examRepository,
            University.exam.repository.StudentActiveSessionRepository studentActiveSessionRepository,
            University.exam.repository.AdminRepository adminRepository,
            University.exam.repository.QuestionRepository questionRepository,
            University.exam.repository.ExamAttemptRepository examAttemptRepository,
            University.exam.repository.SubmissionRepository submissionRepository,
            University.exam.repository.StudentLoginAttemptRepository studentLoginAttemptRepository,
            University.exam.repository.ExamEligibleStudentRepository examEligibleStudentRepository) {
        this.paperRepository = paperRepository;
        this.studentRepository = studentRepository;
        this.examRepository = examRepository;
        this.studentActiveSessionRepository = studentActiveSessionRepository;
        this.adminRepository = adminRepository;
        this.questionRepository = questionRepository;
        this.examAttemptRepository = examAttemptRepository;
        this.submissionRepository = submissionRepository;
        this.studentLoginAttemptRepository = studentLoginAttemptRepository;
        this.examEligibleStudentRepository = examEligibleStudentRepository;
    }

    @GetMapping("/")
    public String login() {
        return "auth/student_login";
    }

    @GetMapping("/login")
    public String loginGetFallback() {
        return "redirect:/";
    }

    @org.springframework.web.bind.annotation.PostMapping("/login")
    public String performLogin(String enrollmentNo, String password, jakarta.servlet.http.HttpSession session, jakarta.servlet.http.HttpServletRequest request) {
        if (enrollmentNo == null || password == null) {
            return "redirect:/?error=invalid_credentials";
        }
        String trimmedEnrollment = enrollmentNo.trim();
        String trimmedPassword = password.trim();

        if (trimmedEnrollment.isEmpty() || trimmedPassword.isEmpty()) {
            return "redirect:/?error=invalid_credentials";
        }

        java.util.Optional<University.exam.Entity.Student> studentOpt = studentRepository.findByEnrollmentNo(trimmedEnrollment);
        if (studentOpt.isEmpty()) {
            return "redirect:/?error=invalid_credentials";
        }
        University.exam.Entity.Student student = studentOpt.get();
        String dbPassword = student.getPassword();
        if (dbPassword == null || (!dbPassword.equals(password) && !dbPassword.equals(trimmedPassword))) {
            return "redirect:/?error=invalid_credentials";
        }

        // Check if student is eligible for at least one active/published exam matching their semester
        if (!isStudentEligibleForActiveExams(trimmedEnrollment, student.getSemester())) {
            return "redirect:/?error=not_eligible";
        }

        // Get request details
        String ipAddress = request.getRemoteAddr();
        String userAgent = request.getHeader("User-Agent");
        String browserInfo = getBrowserInfo(userAgent);
        String deviceInfo = getDeviceInfo(userAgent);

        // Enforce single active session per student account: Check if an ACTIVE session already exists
        java.util.Optional<University.exam.Entity.StudentActiveSession> activeSessionOpt = 
            studentActiveSessionRepository.findByStudentIdAndStatus(trimmedEnrollment, "ACTIVE");
             
        if (activeSessionOpt.isPresent()) {
            // Block login immediately since an active session already exists
            University.exam.Entity.StudentLoginAttempt attempt = new University.exam.Entity.StudentLoginAttempt(
                trimmedEnrollment, ipAddress, browserInfo, deviceInfo, "BLOCKED"
            );
            studentLoginAttemptRepository.save(attempt);
            return "redirect:/?error=already_logged_in";
        }

        // Rotate session ID to prevent session fixation before registering active session
        request.changeSessionId();

        // Log successful login attempt
        University.exam.Entity.StudentLoginAttempt attempt = new University.exam.Entity.StudentLoginAttempt(
            trimmedEnrollment, ipAddress, browserInfo, deviceInfo, "SUCCESS"
        );
        studentLoginAttemptRepository.save(attempt);

        // Preserve audit history: only remove stale record if same sessionId somehow existed with same student
        studentActiveSessionRepository.findBySessionId(session.getId()).ifPresent(s -> {
            if ("TERMINATED".equalsIgnoreCase(s.getStatus())) {
                s.setStatus("COMPLETED");
            }
            studentActiveSessionRepository.delete(s);
            studentActiveSessionRepository.flush();
        });

        // Register the new active session
        University.exam.Entity.StudentActiveSession newSession = new University.exam.Entity.StudentActiveSession(
            trimmedEnrollment, session.getId(), ipAddress, browserInfo, deviceInfo
        );
        newSession.setStatus("ACTIVE");
        studentActiveSessionRepository.save(newSession);

        // Mock authentication
        session.setAttribute("loggedInStudent", trimmedEnrollment);
        session.setAttribute("enrollment_no", trimmedEnrollment);
        
        // Redirect to student dashboard (with sidebar) after login
        return "redirect:/student/dashboard";
    }

    private boolean isStudentEligibleForActiveExams(String enrollmentNo, String studentSem) {
        // 1. If there are any eligible students imported in the database, the student must exist in the list.
        long totalEligibleCount = examEligibleStudentRepository.count();
        if (totalEligibleCount > 0 && !examEligibleStudentRepository.existsByEnrollmentNo(enrollmentNo)) {
            return false;
        }

        boolean foundAnyMatching = false;
        boolean eligibleForAtLeastOne = false;

        // 2. Check published/active papers matching their semester
        java.util.List<University.exam.Entity.Paper> papers = paperRepository.findAll();
        if (papers != null) {
            for (University.exam.Entity.Paper p : papers) {
                String status = p.getExamStatus();
                if (University.exam.Entity.Student.matchesSemester(studentSem, p.getSemester())
                        && ("ACTIVE".equals(status) || "PUBLISHED".equals(status))) {
                    java.util.List<University.exam.Entity.Question> questions = questionRepository.findByPaperId(p.getId());
                    if (questions != null && !questions.isEmpty()) {
                        foundAnyMatching = true;
                        long count = examEligibleStudentRepository.countByExamIdAndExamType(p.getId(), "PAPER");
                        if (count == 0 || examEligibleStudentRepository.existsByExamIdAndExamTypeAndEnrollmentNo(p.getId(), "PAPER", enrollmentNo)) {
                            eligibleForAtLeastOne = true;
                        }
                    }
                }
            }
        }

        // 3. Check published/active traditional exams matching their semester
        java.util.List<University.exam.Entity.Exam> exams = examRepository.findAll();
        if (exams != null) {
            for (University.exam.Entity.Exam e : exams) {
                String status = e.getExamStatus();
                if (University.exam.Entity.Student.matchesSemester(studentSem, e.getSemester())
                        && ("ACTIVE".equals(status) || "PUBLISHED".equals(status))) {
                    java.util.List<University.exam.Entity.Question> questions = questionRepository.findByExamId(e.getId());
                    if (questions != null && !questions.isEmpty()) {
                        foundAnyMatching = true;
                        long count = examEligibleStudentRepository.countByExamIdAndExamType(e.getId(), "EXAM");
                        if (count == 0 || examEligibleStudentRepository.existsByExamIdAndExamTypeAndEnrollmentNo(e.getId(), "EXAM", enrollmentNo)) {
                            eligibleForAtLeastOne = true;
                        }
                    }
                }
            }
        }

        return !foundAnyMatching || eligibleForAtLeastOne;
    }

    private String getBrowserInfo(String userAgent) {
        if (userAgent == null) return "Unknown";
        String ua = userAgent.toLowerCase();
        if (ua.contains("edg")) return "Edge";
        if (ua.contains("chrome") && !ua.contains("chromium")) return "Chrome";
        if (ua.contains("safari") && !ua.contains("chrome")) return "Safari";
        if (ua.contains("firefox")) return "Firefox";
        if (ua.contains("opr") || ua.contains("opera")) return "Opera";
        return "Browser";
    }

    private String getDeviceInfo(String userAgent) {
        if (userAgent == null) return "Unknown";
        String ua = userAgent.toLowerCase();
        if (ua.contains("android")) return "Android Device";
        if (ua.contains("iphone") || ua.contains("ipad")) return "iOS Device";
        if (ua.contains("windows")) return "Windows PC";
        if (ua.contains("macintosh") || ua.contains("mac os x")) return "macOS Device";
        if (ua.contains("linux")) return "Linux PC";
        return "Mobile/Desktop";
    }

    @GetMapping("/student/logout")
    public String studentLogout(jakarta.servlet.http.HttpSession session) {
        if (session != null) {
            session.invalidate();
        }
        return "redirect:/";
    }

    @GetMapping("/logout")
    public String logout(jakarta.servlet.http.HttpSession session) {
        boolean wasAdmin = false;
        if (session != null) {
            wasAdmin = session.getAttribute("loggedInAdmin") != null && session.getAttribute("loggedInStudent") == null;
            session.invalidate();
        }
        return wasAdmin ? "redirect:/admin-login" : "redirect:/";
    }

 
    @GetMapping("/student/rules")
    public String genericRules(jakarta.servlet.http.HttpSession session, org.springframework.ui.Model model, @org.springframework.web.bind.annotation.RequestParam(name = "error", required = false) String error) {
        if (session.getAttribute("loggedInStudent") == null) return "redirect:/";

        String enrollmentNo = (String) session.getAttribute("loggedInStudent");
        
        // Check for ongoing attempt/submission to force resume screen
        java.util.List<University.exam.Entity.ExamAttempt> attempts = examAttemptRepository.findByStudentEnrollmentNo(enrollmentNo);
        if (attempts != null) {
            for (University.exam.Entity.ExamAttempt attempt : attempts) {
                if ("Ongoing".equals(attempt.getStatus())) {
                    return "redirect:/student/exam/resume";
                }
            }
        }
        java.util.List<University.exam.Entity.Submission> submissions = submissionRepository.findByStudentEnrollmentNo(enrollmentNo);
        if (submissions != null) {
            for (University.exam.Entity.Submission sub : submissions) {
                if ("Ongoing".equals(sub.getStatus())) {
                    return "redirect:/student/exam/resume";
                }
            }
        }

        University.exam.Entity.Student student = studentRepository.findByEnrollmentNo(enrollmentNo).orElse(null);
        String studentSem = student != null ? student.getSemester() : "Semester 3";

        // Check if admin has uploaded a paper now (filtered by semester)
        java.util.List<University.exam.Entity.Paper> papers = paperRepository.findAll();
        java.util.List<University.exam.Entity.Paper> matchingPapers = new java.util.ArrayList<>();
        if (papers != null) {
            for (University.exam.Entity.Paper p : papers) {
                if (University.exam.Entity.Student.matchesSemester(studentSem, p.getSemester()) && !"ENDED".equals(p.getExamStatus())) {
                    // Avoid redirect loops by making sure the paper has questions
                    java.util.List<University.exam.Entity.Question> questions = questionRepository.findByPaperId(p.getId());
                    if (questions != null && !questions.isEmpty()) {
                        matchingPapers.add(p);
                    }
                }
            }
        }

        if (!matchingPapers.isEmpty()) {
            matchingPapers.sort((p1, p2) -> p2.getId().compareTo(p1.getId()));
            University.exam.Entity.Paper targetPaper = matchingPapers.get(0);
            // --- Eligibility Check for PDF-Based Paper ---
            long eligibleCountForPaper = examEligibleStudentRepository.countByExamIdAndExamType(targetPaper.getId(), "PAPER");
            if (eligibleCountForPaper > 0) {
                // An eligibility list exists — check if this student is on it
                if (!examEligibleStudentRepository.existsByExamIdAndExamTypeAndEnrollmentNo(targetPaper.getId(), "PAPER", enrollmentNo)) {
                    // Student not eligible
                    model.addAttribute("enrollmentNo", enrollmentNo);
                    model.addAttribute("examName", targetPaper.getSubject() + " (Sem " + targetPaper.getSemester() + ")");
                    return "student/not_eligible";
                }
            }
            return "redirect:/student/exam/paper-rules/" + targetPaper.getId();
        }

        // Fallback: If no papers, find the latest traditional exam matching their semester
        java.util.List<University.exam.Entity.Exam> exams = examRepository.findAll();
        java.util.List<University.exam.Entity.Exam> matchingExams = new java.util.ArrayList<>();
        if (exams != null) {
            for (University.exam.Entity.Exam e : exams) {
                if (University.exam.Entity.Student.matchesSemester(studentSem, e.getSemester()) && !"ENDED".equals(e.getExamStatus())) {
                    // Avoid redirect loops by making sure the exam has questions
                    java.util.List<University.exam.Entity.Question> questions = questionRepository.findByExamId(e.getId());
                    if (questions != null && !questions.isEmpty()) {
                        matchingExams.add(e);
                    }
                }
            }
        }

        if (!matchingExams.isEmpty()) {
            matchingExams.sort((e1, e2) -> e2.getId().compareTo(e1.getId()));
            University.exam.Entity.Exam targetExam = matchingExams.get(0);
            // --- Eligibility Check for Traditional Exam ---
            long eligibleCountForExam = examEligibleStudentRepository.countByExamIdAndExamType(targetExam.getId(), "EXAM");
            if (eligibleCountForExam > 0) {
                // An eligibility list exists — check if this student is on it
                if (!examEligibleStudentRepository.existsByExamIdAndExamTypeAndEnrollmentNo(targetExam.getId(), "EXAM", enrollmentNo)) {
                    // Student not eligible
                    model.addAttribute("enrollmentNo", enrollmentNo);
                    model.addAttribute("examName", targetExam.getExamName() + " (Sem " + targetExam.getSemester() + ")");
                    return "student/not_eligible";
                }
            }
            return "redirect:/student/exam/rules/" + targetExam.getId();
        }

        // Create a mock exam so the rules.html template doesn't crash
        University.exam.Entity.Exam mockExam = new University.exam.Entity.Exam();
        mockExam.setId(0L); // Use 0 to indicate it's a mock
        mockExam.setExamName("Waiting for Exam...");
        mockExam.setSubject("Please wait for the admin to upload the paper.");
        mockExam.setExamDuration(120);
        mockExam.setTotalMarks(100.0);
        
        if (error != null) {
            model.addAttribute("error", error);
        }
        
        model.addAttribute("exam", mockExam);
        model.addAttribute("isFallback", true);
        return "student/rules";
    }

    @GetMapping("/student/rules/start")
    public String startFallbackExam(jakarta.servlet.http.HttpSession session) {
        if (session.getAttribute("loggedInStudent") == null) return "redirect:/";
        return "redirect:/student/rules";
    }

    @GetMapping("/admin-login")
    public String adminLogin() {
        return "auth/admin_login";
    }

    @org.springframework.web.bind.annotation.PostMapping("/admin-login")
    public String performAdminLogin(String adminName, String password, jakarta.servlet.http.HttpSession session, jakarta.servlet.http.HttpServletRequest request) {
        if (adminName == null || password == null) {
            return "redirect:/admin-login?error=invalid_credentials";
        }

        // Auto-seed admin if no admin exists in the database
        if (adminRepository.count() == 0) {
            adminRepository.save(new University.exam.Entity.Admin(null, "admin", "admin", "admin@ljku.edu.in"));
        }

        String trimmedAdminName = adminName.trim();
        String trimmedPassword = password.trim();
        if (trimmedAdminName.isEmpty() || trimmedPassword.isEmpty()) {
            return "redirect:/admin-login?error=invalid_credentials";
        }

        java.util.List<University.exam.Entity.Admin> admins = adminRepository.findByAdminNameIgnoreCase(trimmedAdminName);
        if (admins != null && !admins.isEmpty()) {
            for (University.exam.Entity.Admin admin : admins) {
                String dbPassword = admin.getPassword();
                if (dbPassword != null && (dbPassword.equals(password) || dbPassword.equals(trimmedPassword))) {
                    // Rotate session ID to prevent session fixation
                    request.changeSessionId();
                    session.setAttribute("loggedInAdmin", admin.getAdminName());
                    return "redirect:/admin/dashboard";
                }
            }
            return "redirect:/admin-login?error=invalid_credentials";
        }

        return "redirect:/admin-login?error=invalid_credentials";
    } 
}