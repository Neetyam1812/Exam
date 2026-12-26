package University.exam.controller;

import University.exam.Entity.Admin;
import University.exam.Entity.Student;
import University.exam.Entity.Result;
import University.exam.Entity.Paper;
import University.exam.Entity.Submission;
import University.exam.repository.AdminRepository;
import University.exam.repository.StudentRepository;
import University.exam.repository.ResultRepository;
import University.exam.repository.PaperRepository;
import University.exam.repository.SubmissionRepository;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.*;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/admin")
public class AdminPagesController {

    private final StudentRepository studentRepository;
    private final AdminRepository adminRepository;
    private final PaperRepository paperRepository;
    private final ResultRepository resultRepository;
    private final SubmissionRepository submissionRepository;

    public AdminPagesController(
            StudentRepository studentRepository,
            AdminRepository adminRepository,
            PaperRepository paperRepository,
            ResultRepository resultRepository,
            SubmissionRepository submissionRepository) {
        this.studentRepository = studentRepository;
        this.adminRepository = adminRepository;
        this.paperRepository = paperRepository;
        this.resultRepository = resultRepository;
        this.submissionRepository = submissionRepository;
    }

    private Admin getLoggedInAdmin(HttpSession session) {
        if (session == null) {
            return null;
        }
        String adminName = (String) session.getAttribute("loggedInAdmin");
        if (adminName == null) {
            return null;
        }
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

    // ==========================================
    // 1. STUDENTS MANAGEMENT
    // ==========================================
    @GetMapping("/students")
    public String listStudents(
            @RequestParam(value = "search", required = false) String search,
            @RequestParam(value = "semester", required = false) String semester,
            @RequestParam(value = "division", required = false) String division,
            HttpSession session, Model model) {
        Admin admin = getLoggedInAdmin(session);
        if (admin == null) return "redirect:/admin-login";
        
        addAdminAttributes(session, model);
        
        List<Student> students = studentRepository.findAll();
        
        // Filter list in memory
        List<Student> filteredStudents = students.stream().filter(s -> {
            boolean matches = true;
            if (search != null && !search.trim().isEmpty()) {
                String q = search.trim().toLowerCase();
                boolean nameMatches = s.getStudentName() != null && s.getStudentName().toLowerCase().contains(q);
                boolean enrollMatches = s.getEnrollmentNo() != null && s.getEnrollmentNo().toLowerCase().contains(q);
                matches = nameMatches || enrollMatches;
            }
            if (matches && semester != null && !semester.trim().isEmpty()) {
                matches = Student.matchesSemester(s.getSemester(), semester);
            }
            if (matches && division != null && !division.trim().isEmpty()) {
                matches = division.equalsIgnoreCase(s.getDivision());
            }
            return matches;
        }).collect(Collectors.toList());
        
        // Sort by enrollment number
        filteredStudents.sort((s1, s2) -> {
            String e1 = s1.getEnrollmentNo() != null ? s1.getEnrollmentNo() : "";
            String e2 = s2.getEnrollmentNo() != null ? s2.getEnrollmentNo() : "";
            return e1.compareToIgnoreCase(e2);
        });
        
        model.addAttribute("students", filteredStudents);
        model.addAttribute("selectedSemester", semester);
        model.addAttribute("selectedDivision", division);
        model.addAttribute("searchQuery", search);
        
        // Add distinct semesters and divisions for dropdown filters
        Set<String> semesters = new HashSet<>();
        Set<String> divisions = new HashSet<>();
        for (Student s : students) {
            if (s != null) {
                if (s.getSemester() != null) {
                    semesters.add(s.getSemester());
                }
                if (s.getDivision() != null) {
                    divisions.add(s.getDivision());
                }
            }
        }
        model.addAttribute("distinctSemesters", semesters);
        model.addAttribute("distinctDivisions", divisions);
        
        return "admin/view_students";
    }

    @PostMapping("/students/add")
    public String addStudent(
            @RequestParam("studentName") String studentName,
            @RequestParam("enrollmentNo") String enrollmentNo,
            @RequestParam("division") String division,
            @RequestParam("rollNo") Integer rollNo,
            @RequestParam("phoneNo") String phoneNo,
            @RequestParam("semester") String semester,
            @RequestParam("password") String password,
            HttpSession session, RedirectAttributes redirectAttributes) {
        Admin admin = getLoggedInAdmin(session);
        if (admin == null) return "redirect:/admin-login";

        String cleanName = studentName != null ? studentName.trim() : "";
        String cleanEnroll = enrollmentNo != null ? enrollmentNo.trim() : "";
        String cleanDiv = division != null ? division.trim() : "";
        String cleanPhone = phoneNo != null ? phoneNo.trim() : "";
        String cleanSem = semester != null ? semester.trim() : "";

        if (cleanName.isEmpty() || cleanEnroll.isEmpty() || cleanDiv.isEmpty() || cleanSem.isEmpty() || password == null || password.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "All required fields must be filled in.");
            return "redirect:/admin/students";
        }
        if (cleanName.length() > 100 || cleanEnroll.length() > 20 || cleanDiv.length() > 20 || cleanPhone.length() > 15 || cleanSem.length() > 50 || password.length() > 100) {
            redirectAttributes.addFlashAttribute("errorMessage", "One or more fields exceed the allowed character length.");
            return "redirect:/admin/students";
        }

        if (studentRepository.findByEnrollmentNo(cleanEnroll).isPresent()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Student with Enrollment Number " + cleanEnroll + " already exists!");
            return "redirect:/admin/students";
        }

        Student student = new Student();
        student.setStudentName(cleanName);
        student.setEnrollmentNo(cleanEnroll);
        student.setDivision(cleanDiv);
        student.setRollNo(rollNo);
        student.setPhoneNo(cleanPhone);
        student.setSemester(cleanSem);
        student.setPassword(password); // Save plain text credentials to align with existing project database architecture

        studentRepository.save(student);
        redirectAttributes.addFlashAttribute("successMessage", "Student " + cleanName + " registered successfully!");
        return "redirect:/admin/students";
    }

    @PostMapping("/students/delete/{id}")
    public String deleteStudent(@PathVariable("id") Long id, HttpSession session, RedirectAttributes redirectAttributes) {
        Admin admin = getLoggedInAdmin(session);
        if (admin == null) return "redirect:/admin-login";

        try {
            studentRepository.deleteById(id);
            redirectAttributes.addFlashAttribute("successMessage", "Student record deleted successfully!");
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            redirectAttributes.addFlashAttribute("errorMessage", "Cannot delete student because exam attempts, submissions, or activity records exist for this student.");
        }
        return "redirect:/admin/students";
    }

    // ==========================================
    // 2. PERFORMANCE REPORTS
    // ==========================================
    @GetMapping("/reports")
    public String viewReports(HttpSession session, Model model) {
        Admin admin = getLoggedInAdmin(session);
        if (admin == null) return "redirect:/admin-login";
        addAdminAttributes(session, model);

        // Retrieve all papers uploaded by this admin
        List<Paper> papers = paperRepository.findByAdminId(admin.getId());
        Map<Long, List<Result>> resultsByPaperId = new HashMap<>();
        for (Result res : resultRepository.findAll()) {
            if (res.getSubmission() != null && res.getSubmission().getPaper() != null
                    && res.getSubmission().getPaper().getAdmin() != null
                    && admin.getId().equals(res.getSubmission().getPaper().getAdmin().getId())) {
                resultsByPaperId.computeIfAbsent(res.getSubmission().getPaper().getId(), k -> new ArrayList<>()).add(res);
            }
        }
        
        // Paper/Subject Wise stats calculation keyed by paperId to prevent cross-semester collisions and double counting
        Map<Long, Map<String, Object>> subjectStats = new LinkedHashMap<>();
        
        for (Paper paper : papers) {
            String subject = paper.getSubject();
            if (subject == null) continue;
            
            Map<String, Object> stats = subjectStats.computeIfAbsent(paper.getId(), k -> {
                Map<String, Object> st = new HashMap<>();
                st.put("subjectName", subject);
                st.put("courseName", paper.getCourse());
                st.put("semester", paper.getSemester());
                st.put("totalSubmissions", 0L);
                st.put("passedCount", 0L);
                st.put("failedCount", 0L);
                st.put("highestMarks", 0.0);
                st.put("lowestMarks", 1000.0);
                st.put("totalObtained", 0.0);
                st.put("totalPaperMarks", paper.getTotalMarks() != null ? paper.getTotalMarks() : 100.0);
                return st;
            });
            
            // Fetch results for this exact paper once
            List<Result> results = resultsByPaperId.getOrDefault(paper.getId(), Collections.emptyList());
            for (Result res : results) {
                stats.put("totalSubmissions", (long)stats.get("totalSubmissions") + 1);
                double marks = res.getObtainedMarks() != null ? res.getObtainedMarks() : 0.0;
                stats.put("totalObtained", (double)stats.get("totalObtained") + marks);
                
                double highest = (double)stats.get("highestMarks");
                if (marks > highest) {
                    stats.put("highestMarks", marks);
                }
                
                double lowest = (double)stats.get("lowestMarks");
                if (marks < lowest) {
                    stats.put("lowestMarks", marks);
                }
                
                String status = res.getResultStatus();
                if ("PASSED".equalsIgnoreCase(status) || "PASS".equalsIgnoreCase(status)) {
                    stats.put("passedCount", (long)stats.get("passedCount") + 1);
                } else if ("FAILED".equalsIgnoreCase(status) || "FAIL".equalsIgnoreCase(status)) {
                    stats.put("failedCount", (long)stats.get("failedCount") + 1);
                }
            }
        }
        
        // Finalize calculations for subjects
        List<Map<String, Object>> subjectStatsList = new ArrayList<>();
        long totalExams = papers.size();
        long totalSubmissions = 0;
        long totalPassed = 0;
        double allObtained = 0.0;
        
        for (Map<String, Object> stats : subjectStats.values()) {
            long count = (long)stats.get("totalSubmissions");
            if (count > 0) {
                double avg = (double)stats.get("totalObtained") / count;
                stats.put("averageMarks", Math.round(avg * 100.0) / 100.0);
                
                double passRate = ((double)(long)stats.get("passedCount") / count) * 100.0;
                stats.put("passRate", Math.round(passRate * 10.0) / 10.0);
                
                totalSubmissions += count;
                totalPassed += (long)stats.get("passedCount");
                allObtained += (double)stats.get("totalObtained");
            } else {
                stats.put("averageMarks", 0.0);
                stats.put("passRate", 0.0);
                stats.put("lowestMarks", 0.0);
            }
            if ((double)stats.get("lowestMarks") == 1000.0) {
                stats.put("lowestMarks", 0.0);
            }
            
            subjectStatsList.add(stats);
        }
        
        double overallPassRate = totalSubmissions > 0 ? ((double)totalPassed / totalSubmissions) * 100.0 : 0.0;
        double overallAverage = totalSubmissions > 0 ? (allObtained / totalSubmissions) : 0.0;
        
        // Division Wise performance
        List<Student> students = studentRepository.findAll();
        Map<String, Map<String, Object>> divisionStats = new LinkedHashMap<>();
        
        for (Student student : students) {
            String divKey = (student.getSemester() != null ? student.getSemester() : "Sem 3") + " - " + (student.getDivision() != null ? student.getDivision() : "A");
            divisionStats.computeIfAbsent(divKey, k -> {
                Map<String, Object> stats = new HashMap<>();
                stats.put("divisionKey", k);
                stats.put("totalStudents", 0L);
                stats.put("examAttempts", 0L);
                return stats;
            });
            
            Map<String, Object> stats = divisionStats.get(divKey);
            stats.put("totalStudents", (long)stats.get("totalStudents") + 1);
        }
        
        // Count attempts for each student/division
        for (Submission sub : submissionRepository.findByPaperAdminId(admin.getId())) {
            if (sub.getStudent() != null) {
                String divKey = (sub.getStudent().getSemester() != null ? sub.getStudent().getSemester() : "Sem 3") + " - " + (sub.getStudent().getDivision() != null ? sub.getStudent().getDivision() : "A");
                Map<String, Object> stats = divisionStats.get(divKey);
                if (stats != null) {
                    stats.put("examAttempts", (long)stats.get("examAttempts") + 1);
                }
            }
        }
        
        model.addAttribute("subjectStats", subjectStatsList);
        model.addAttribute("divisionStats", new ArrayList<>(divisionStats.values()));
        model.addAttribute("totalExamsCount", totalExams);
        model.addAttribute("totalSubmissionsCount", totalSubmissions);
        model.addAttribute("overallPassRate", Math.round(overallPassRate * 10.0) / 10.0);
        model.addAttribute("overallAverageScore", Math.round(overallAverage * 100.0) / 100.0);
        
        // Distinct filters for PDF export linkage
        model.addAttribute("distinctSubjects", resultRepository.findDistinctSubjectNamesByAdminId(admin.getId()));
        model.addAttribute("distinctSemesters", resultRepository.findDistinctSemestersByAdminId(admin.getId()));
        model.addAttribute("distinctDivisions", resultRepository.findDistinctDivisionsByAdminId(admin.getId()));

        return "admin/reports";
    }

    // ==========================================
    // 3. ACCOUNT SETTINGS
    // ==========================================
    @GetMapping("/settings")
    public String viewSettings(HttpSession session, Model model) {
        Admin admin = getLoggedInAdmin(session);
        if (admin == null) return "redirect:/admin-login";
        
        addAdminAttributes(session, model);
        model.addAttribute("admin", admin);
        
        return "admin/settings";
    }

    @PostMapping("/settings/profile")
    public String updateProfile(
            @RequestParam("adminName") String adminName,
            @RequestParam("email") String email,
            HttpSession session, RedirectAttributes redirectAttributes) {
        Admin admin = getLoggedInAdmin(session);
        if (admin == null) return "redirect:/admin-login";

        // Check if username is already taken by another admin
        List<Admin> matches = adminRepository.findByAdminNameIgnoreCase(adminName.trim());
        if (matches != null && !matches.isEmpty() && !matches.get(0).getId().equals(admin.getId())) {
            redirectAttributes.addFlashAttribute("errorMessage", "Username '" + adminName + "' is already taken.");
            return "redirect:/admin/settings";
        }

        admin.setAdminName(adminName.trim());
        admin.setEmail(email.trim());
        adminRepository.save(admin);
        
        // Update session username
        session.setAttribute("loggedInAdmin", admin.getAdminName());
        
        redirectAttributes.addFlashAttribute("successMessage", "Profile updated successfully!");
        return "redirect:/admin/settings";
    }

    @PostMapping("/settings/password")
    public String updatePassword(
            @RequestParam("currentPassword") String currentPassword,
            @RequestParam("newPassword") String newPassword,
            @RequestParam("confirmPassword") String confirmPassword,
            HttpSession session, RedirectAttributes redirectAttributes) {
        Admin admin = getLoggedInAdmin(session);
        if (admin == null) return "redirect:/admin-login";

        if (admin.getPassword() == null || !admin.getPassword().equals(currentPassword)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Incorrect current password!");
            return "redirect:/admin/settings";
        }

        if (!newPassword.equals(confirmPassword)) {
            redirectAttributes.addFlashAttribute("errorMessage", "New passwords do not match!");
            return "redirect:/admin/settings";
        }

        admin.setPassword(newPassword);
        adminRepository.save(admin);

        redirectAttributes.addFlashAttribute("successMessage", "Password updated successfully!");
        return "redirect:/admin/settings";
    }
}
