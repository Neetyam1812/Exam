package University.exam.controller;

import University.exam.Entity.Admin;
import University.exam.Entity.Student;
import University.exam.Entity.StudentActiveSession;
import University.exam.Entity.StudentLoginAttempt;
import University.exam.Entity.ExamViolation;
import University.exam.Entity.ExamEligibleStudent;
import University.exam.repository.ExamEligibleStudentRepository;
import University.exam.repository.AdminRepository;
import University.exam.repository.StudentRepository;
import University.exam.repository.StudentActiveSessionRepository;
import University.exam.repository.StudentLoginAttemptRepository;
import University.exam.repository.ExamViolationRepository;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Controller
@RequestMapping("/admin/sessions")
public class AdminSessionController {

    private final AdminRepository adminRepository;
    private final StudentRepository studentRepository;
    private final ExamEligibleStudentRepository eligibleStudentRepository;
    private final StudentActiveSessionRepository studentActiveSessionRepository;
    private final StudentLoginAttemptRepository studentLoginAttemptRepository;
    private final ExamViolationRepository examViolationRepository;

    public AdminSessionController(
            AdminRepository adminRepository,
            StudentRepository studentRepository,
            ExamEligibleStudentRepository eligibleStudentRepository,
            StudentActiveSessionRepository studentActiveSessionRepository,
            StudentLoginAttemptRepository studentLoginAttemptRepository,
            ExamViolationRepository examViolationRepository) {
        this.adminRepository = adminRepository;
        this.studentRepository = studentRepository;
        this.eligibleStudentRepository = eligibleStudentRepository;
        this.studentActiveSessionRepository = studentActiveSessionRepository;
        this.studentLoginAttemptRepository = studentLoginAttemptRepository;
        this.examViolationRepository = examViolationRepository;
    }

    private Admin getLoggedInAdmin(HttpSession session) {
        if (session == null) return null;
        String adminName = (String) session.getAttribute("loggedInAdmin");
        if (adminName == null) return null;
        List<Admin> admins = adminRepository.findByAdminNameIgnoreCase(adminName.trim());
        if (admins != null && !admins.isEmpty()) {
            return admins.get(0);
        }
        return null;
    }

    private void addAdminAttributes(HttpSession session, Model model) {
        String adminName = (String) session.getAttribute("loggedInAdmin");
        model.addAttribute("adminName", adminName != null ? adminName : "Super Admin");
        model.addAttribute("logoUrl", "/images/logo.png");
    }

    @GetMapping
    public String viewSessions(HttpSession session, Model model) {
        Admin admin = getLoggedInAdmin(session);
        if (admin == null) return "redirect:/admin-login";

        addAdminAttributes(session, model);
        model.addAttribute("activeMenu", "sessions");

        List<ExamEligibleStudent> eligibleStudents = eligibleStudentRepository.findAll();
        Map<String, ExamEligibleStudent> uniqueEligibleMap = new LinkedHashMap<>();
        for (ExamEligibleStudent es : eligibleStudents) {
            if (es.getEnrollmentNo() != null && !es.getEnrollmentNo().trim().isEmpty()) {
                uniqueEligibleMap.putIfAbsent(es.getEnrollmentNo().trim(), es);
            }
        }

        // Batch-load sessions, login attempts, violations, and students to avoid N+1 queries
        Map<String, StudentActiveSession> latestSessionMap = new HashMap<>();
        for (StudentActiveSession s : studentActiveSessionRepository.findAll()) {
            if (s == null || s.getStudentId() == null) continue;
            StudentActiveSession existing = latestSessionMap.get(s.getStudentId());
            if (existing == null || (s.getLoginTime() != null
                    && (existing.getLoginTime() == null || s.getLoginTime().isAfter(existing.getLoginTime())))) {
                latestSessionMap.put(s.getStudentId(), s);
            }
        }

        Map<String, List<StudentLoginAttempt>> attemptsByStudent = new HashMap<>();
        Map<String, Long> blockedCountByStudent = new HashMap<>();
        List<StudentLoginAttempt> blockedAttempts = new ArrayList<>();
        for (StudentLoginAttempt a : studentLoginAttemptRepository.findAll()) {
            if (a == null || a.getStudentId() == null) continue;
            attemptsByStudent.computeIfAbsent(a.getStudentId(), k -> new ArrayList<>()).add(a);
            if ("BLOCKED".equals(a.getResult())) {
                blockedCountByStudent.merge(a.getStudentId(), 1L, Long::sum);
                blockedAttempts.add(a);
            }
        }
        attemptsByStudent.values().forEach(list -> list.sort((a1, a2) -> {
            if (a1.getAttemptTime() == null && a2.getAttemptTime() == null) return 0;
            if (a1.getAttemptTime() == null) return 1;
            if (a2.getAttemptTime() == null) return -1;
            return a2.getAttemptTime().compareTo(a1.getAttemptTime());
        }));
        blockedAttempts.sort((a1, a2) -> {
            if (a1.getAttemptTime() == null && a2.getAttemptTime() == null) return 0;
            if (a1.getAttemptTime() == null) return 1;
            if (a2.getAttemptTime() == null) return -1;
            return a2.getAttemptTime().compareTo(a1.getAttemptTime());
        });

        Map<String, List<ExamViolation>> violationsByStudent = new HashMap<>();
        for (ExamViolation v : examViolationRepository.findAll()) {
            if (v == null || v.getStudentId() == null) continue;
            violationsByStudent.computeIfAbsent(v.getStudentId(), k -> new ArrayList<>()).add(v);
        }
        violationsByStudent.values().forEach(list -> list.sort((v1, v2) -> {
            if (v1.getTime() == null && v2.getTime() == null) return 0;
            if (v1.getTime() == null) return 1;
            if (v2.getTime() == null) return -1;
            return v2.getTime().compareTo(v1.getTime());
        }));

        Map<String, String> studentNamesMap = new HashMap<>();
        for (Student st : studentRepository.findAll()) {
            if (st != null && st.getEnrollmentNo() != null) {
                studentNamesMap.put(st.getEnrollmentNo(), st.getStudentName());
            }
        }

        List<Map<String, Object>> studentSessionsList = new ArrayList<>();

        for (ExamEligibleStudent student : uniqueEligibleMap.values()) {
            Map<String, Object> data = new HashMap<>();
            data.put("studentName", student.getStudentName());
            data.put("enrollmentNo", student.getEnrollmentNo());

            StudentActiveSession latestSession = latestSessionMap.get(student.getEnrollmentNo());
            String activeSessionStatus = latestSession != null ? latestSession.getStatus() : "No Session";
            data.put("activeSession", activeSessionStatus);
            data.put("session", latestSession);

            // Login attempts
            List<StudentLoginAttempt> attempts = attemptsByStudent.getOrDefault(student.getEnrollmentNo(), Collections.emptyList());
            data.put("loginAttempts", attempts.size());

            String lastAttemptTime = "N/A";
            if (!attempts.isEmpty() && attempts.get(0).getAttemptTime() != null) {
                lastAttemptTime = attempts.get(0).getAttemptTime().format(DateTimeFormatter.ofPattern("hh:mm a"));
            }
            data.put("lastAttempt", lastAttemptTime);

            // Determine status
            long blockedCount = blockedCountByStudent.getOrDefault(student.getEnrollmentNo(), 0L);
            data.put("status", blockedCount > 0 ? "⚠ Suspicious" : "SECURE");
            data.put("blockedAttemptsCount", blockedCount);

            // Fetch proctoring violations
            List<ExamViolation> violations = violationsByStudent.getOrDefault(student.getEnrollmentNo(), Collections.emptyList());
            data.put("violationCount", violations.size());

            String lastViolationTime = "N/A";
            String lastViolationType = "N/A";
            if (!violations.isEmpty()) {
                if (violations.get(0).getTime() != null) {
                    lastViolationTime = violations.get(0).getTime().format(DateTimeFormatter.ofPattern("hh:mm a"));
                }
                lastViolationType = violations.get(0).getEventType();
            }
            data.put("lastViolationTime", lastViolationTime);
            data.put("lastViolationType", lastViolationType);

            studentSessionsList.add(data);
        }

        // Get blocked attempts for the alerts list
        List<Map<String, Object>> alerts = new ArrayList<>();
        for (StudentLoginAttempt blocked : blockedAttempts) {
            Map<String, Object> alert = new HashMap<>();
            alert.put("enrollment", blocked.getStudentId());
            alert.put("time", blocked.getAttemptTime() != null ? blocked.getAttemptTime().format(DateTimeFormatter.ofPattern("hh:mm a")) : "N/A");
            alert.put("ip", blocked.getIpAddress());
            alert.put("browser", blocked.getBrowserInfo());
            alert.put("device", blocked.getDeviceInfo());
            alert.put("studentName", studentNamesMap.getOrDefault(blocked.getStudentId(), "Unknown Student"));
            alerts.add(alert);
        }

        model.addAttribute("studentSessions", studentSessionsList);
        model.addAttribute("suspiciousAlerts", alerts);

        return "admin/sessions";
    }

    @PostMapping("/terminate/{enrollmentNo}")
    public String terminateSession(@PathVariable("enrollmentNo") String enrollmentNo, HttpSession session, RedirectAttributes redirectAttributes) {
        Admin admin = getLoggedInAdmin(session);
        if (admin == null) return "redirect:/admin-login";

        Optional<StudentActiveSession> activeSessionOpt = studentActiveSessionRepository.findByStudentIdAndStatus(enrollmentNo, "ACTIVE");
        if (activeSessionOpt.isPresent()) {
            StudentActiveSession activeSession = activeSessionOpt.get();
            activeSession.setStatus("TERMINATED");
            activeSession.setLogoutTime(LocalDateTime.now());
            studentActiveSessionRepository.save(activeSession);
            redirectAttributes.addFlashAttribute("successMessage", "Active session for enrollment " + enrollmentNo + " has been manually terminated.");
        } else {
            redirectAttributes.addFlashAttribute("errorMessage", "No active session found for enrollment " + enrollmentNo);
        }

        return "redirect:/admin/sessions";
    }

    @GetMapping("/detail/{enrollmentNo}")
    @ResponseBody
    public ResponseEntity<?> getSessionDetail(@PathVariable("enrollmentNo") String enrollmentNo, HttpSession session) {
        Admin admin = getLoggedInAdmin(session);
        if (admin == null) {
            return ResponseEntity.status(401).body("Unauthorized");
        }

        Map<String, Object> detail = new HashMap<>();
        
        // Fetch student info
        Optional<Student> studentOpt = studentRepository.findByEnrollmentNo(enrollmentNo);
        if (studentOpt.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        Student student = studentOpt.get();
        detail.put("studentName", student.getStudentName());
        detail.put("enrollmentNo", student.getEnrollmentNo());

        // Fetch session history
        List<StudentActiveSession> sessions = studentActiveSessionRepository.findByStudentId(enrollmentNo);
        sessions.sort((s1, s2) -> s2.getLoginTime().compareTo(s1.getLoginTime()));

        List<Map<String, Object>> loginHistory = new ArrayList<>();
        Set<String> ipHistory = new LinkedHashSet<>();
        Set<String> deviceHistory = new LinkedHashSet<>();

        for (StudentActiveSession s : sessions) {
            Map<String, Object> map = new HashMap<>();
            map.put("loginTime", s.getLoginTime().format(DateTimeFormatter.ofPattern("yyyy-MM-dd hh:mm a")));
            map.put("logoutTime", s.getLogoutTime() != null ? s.getLogoutTime().format(DateTimeFormatter.ofPattern("yyyy-MM-dd hh:mm a")) : "Active");
            map.put("ip", s.getIpAddress() != null ? s.getIpAddress() : "Unknown");
            map.put("browser", s.getBrowserInfo() != null ? s.getBrowserInfo() : "Unknown");
            map.put("device", s.getDeviceInfo() != null ? s.getDeviceInfo() : "Unknown");
            map.put("status", s.getStatus());
            loginHistory.add(map);

            if (s.getIpAddress() != null) ipHistory.add(s.getIpAddress());
            if (s.getDeviceInfo() != null && s.getBrowserInfo() != null) {
                deviceHistory.add(s.getDeviceInfo() + " (" + s.getBrowserInfo() + ")");
            }
        }

        // Fetch attempt history
        List<StudentLoginAttempt> attempts = studentLoginAttemptRepository.findByStudentIdOrderByAttemptTimeDesc(enrollmentNo);
        List<Map<String, Object>> attemptHistory = new ArrayList<>();
        for (StudentLoginAttempt a : attempts) {
            Map<String, Object> map = new HashMap<>();
            map.put("time", a.getAttemptTime().format(DateTimeFormatter.ofPattern("yyyy-MM-dd hh:mm a")));
            map.put("ip", a.getIpAddress() != null ? a.getIpAddress() : "Unknown");
            map.put("browser", a.getBrowserInfo() != null ? a.getBrowserInfo() : "Unknown");
            map.put("device", a.getDeviceInfo() != null ? a.getDeviceInfo() : "Unknown");
            map.put("result", a.getResult());
            attemptHistory.add(map);

            if (a.getIpAddress() != null) ipHistory.add(a.getIpAddress());
            if (a.getDeviceInfo() != null && a.getBrowserInfo() != null) {
                deviceHistory.add(a.getDeviceInfo() + " (" + a.getBrowserInfo() + ")");
            }
        }

        // Fetch violation history
        List<ExamViolation> violations = examViolationRepository.findByStudentIdOrderByTimeDesc(enrollmentNo);
        List<Map<String, Object>> violationHistory = new ArrayList<>();
        for (ExamViolation v : violations) {
            Map<String, Object> map = new HashMap<>();
            map.put("time", v.getTime().format(DateTimeFormatter.ofPattern("yyyy-MM-dd hh:mm a")));
            map.put("eventType", v.getEventType());
            map.put("examId", v.getExamId() != null ? v.getExamId() : 0L);
            map.put("examType", v.getExamType() != null ? v.getExamType() : "Unknown");
            violationHistory.add(map);
        }

        detail.put("loginHistory", loginHistory);
        detail.put("ipHistory", new ArrayList<>(ipHistory));
        detail.put("deviceHistory", new ArrayList<>(deviceHistory));
        detail.put("attemptHistory", attemptHistory);
        detail.put("violationHistory", violationHistory);

        return ResponseEntity.ok(detail);
    }
}
