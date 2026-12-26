package University.exam.controller;

import University.exam.Entity.*;
import University.exam.repository.*;
import University.exam.service.StudentFileParserService;
import University.exam.service.StudentFileParserService.ParsedStudent;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.ByteArrayOutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/admin/eligible-students")
public class EligibleStudentController {

    private final ExamEligibleStudentRepository eligibleStudentRepository;
    private final EligibilityAuditLogRepository auditLogRepository;
    private final ExamRepository examRepository;
    private final PaperRepository paperRepository;
    private final AdminRepository adminRepository;
    private final ExamAttemptRepository examAttemptRepository;
    private final SubmissionRepository submissionRepository;
    private final StudentFileParserService fileParserService;
    private final StudentRepository studentRepository;

    public EligibleStudentController(
            ExamEligibleStudentRepository eligibleStudentRepository,
            EligibilityAuditLogRepository auditLogRepository,
            ExamRepository examRepository,
            PaperRepository paperRepository,
            AdminRepository adminRepository,
            ExamAttemptRepository examAttemptRepository,
            SubmissionRepository submissionRepository,
            StudentFileParserService fileParserService,
            StudentRepository studentRepository) {
        this.eligibleStudentRepository = eligibleStudentRepository;
        this.auditLogRepository = auditLogRepository;
        this.examRepository = examRepository;
        this.paperRepository = paperRepository;
        this.adminRepository = adminRepository;
        this.examAttemptRepository = examAttemptRepository;
        this.submissionRepository = submissionRepository;
        this.fileParserService = fileParserService;
        this.studentRepository = studentRepository;
    }

    // ──────────────────────────────────────────────────────────
    //  Auth helper
    // ──────────────────────────────────────────────────────────
    private Admin getLoggedInAdmin(HttpSession session) {
        if (session == null) return null;
        String adminName = (String) session.getAttribute("loggedInAdmin");
        if (adminName == null) return null;
        List<Admin> admins = adminRepository.findByAdminNameIgnoreCase(adminName.trim());
        return (admins != null && !admins.isEmpty()) ? admins.get(0) : null;
    }

    private void addAdminAttributes(HttpSession session, Model model) {
        String adminName = (String) session.getAttribute("loggedInAdmin");
        model.addAttribute("adminName", adminName != null ? adminName : "Super Admin");
        model.addAttribute("logoUrl", "/images/logo.png");
    }

    // ──────────────────────────────────────────────────────────
    //  GET /admin/eligible-students  — Dashboard page
    // ──────────────────────────────────────────────────────────
    @GetMapping
    public String dashboard(
            @RequestParam(value = "success", required = false) String success,
            @RequestParam(value = "error", required = false) String error,
            HttpSession session, Model model) {

        Admin admin = getLoggedInAdmin(session);
        if (admin == null) return "redirect:/admin-login";
        addAdminAttributes(session, model);

        // All exams and papers for the upload form dropdowns
        List<Exam> exams = examRepository.findAll();
        exams.sort((a, b) -> b.getId().compareTo(a.getId()));
        List<Paper> papers = paperRepository.findAll();
        papers.sort((a, b) -> b.getId().compareTo(a.getId()));

        model.addAttribute("exams", exams);
        model.addAttribute("papers", papers);

        // Build examNamesMap keyed by examType_id to avoid EXAM vs PAPER ID collisions
        Map<String, String> examNamesMap = new LinkedHashMap<>();
        for (Exam e : exams) {
            String label = (e.getExamName() != null ? e.getExamName() : "Exam") +
                           " (Sem " + (e.getSemester() != null ? e.getSemester() : "?") + ")";
            examNamesMap.put("EXAM_" + e.getId(), label);
        }
        for (Paper p : papers) {
            String label = (p.getSubject() != null ? p.getSubject() : "Paper") +
                           " (Sem " + (p.getSemester() != null ? p.getSemester() : "?") + ")";
            examNamesMap.put("PAPER_" + p.getId(), label);
        }
        model.addAttribute("examNamesMap", examNamesMap);

        // Build exam summary cards: group eligible students by examId + examType
        List<ExamEligibleStudent> allEligible = eligibleStudentRepository.findAllByOrderByImportedAtDesc();

        // Collect unique (examId, examType) pairs
        List<Map<String, Object>> examSummaries = new ArrayList<>();
        Set<String> seenKeys = new LinkedHashSet<>();
        for (ExamEligibleStudent rec : allEligible) {
            String key = rec.getExamType() + "_" + rec.getExamId();
            if (seenKeys.add(key)) {
                long eligibleCount = eligibleStudentRepository.countByExamIdAndExamType(rec.getExamId(), rec.getExamType());

                // Count attempted: for EXAM type use exam attempts, for PAPER use submissions
                long attemptedCount = 0;
                if ("PAPER".equals(rec.getExamType())) {
                    attemptedCount = submissionRepository.findByPaperId(rec.getExamId()).size();
                } else {
                    attemptedCount = examAttemptRepository.countByExamId(rec.getExamId());
                }
                long pendingCount = Math.max(0, eligibleCount - attemptedCount);

                String examDisplayName = examNamesMap.getOrDefault(key,
                    "Exam/Paper #" + rec.getExamId());

                // Determine exam status for lock check
                String examStatus = "UNKNOWN";
                if ("PAPER".equals(rec.getExamType())) {
                    Paper p = paperRepository.findById(rec.getExamId()).orElse(null);
                    if (p != null) examStatus = p.getExamStatus() != null ? p.getExamStatus() : "DRAFT";
                } else {
                    Exam e = examRepository.findById(rec.getExamId()).orElse(null);
                    if (e != null) examStatus = e.getExamStatus() != null ? e.getExamStatus() : "DRAFT";
                }

                Map<String, Object> summary = new LinkedHashMap<>();
                summary.put("examId", rec.getExamId());
                summary.put("examType", rec.getExamType());
                summary.put("examName", examDisplayName);
                summary.put("eligibleCount", eligibleCount);
                summary.put("attemptedCount", attemptedCount);
                summary.put("pendingCount", pendingCount);
                summary.put("examStatus", examStatus);
                summary.put("isLocked", "ACTIVE".equals(examStatus) || "ENDED".equals(examStatus));
                examSummaries.add(summary);
            }
        }
        model.addAttribute("examSummaries", examSummaries);

        // All eligible student records (flat) for the main table
        model.addAttribute("eligibilityList", allEligible);

        // Audit logs (latest first)
        List<EligibilityAuditLog> auditLogs = auditLogRepository.findAllByOrderByUploadDateDesc();
        model.addAttribute("auditLogs", auditLogs);

        // Flash messages
        if (success != null) model.addAttribute("successMessage", success);
        if (error != null) model.addAttribute("errorMessage", error);

        model.addAttribute("reviewMode", false);

        return "admin/eligible_students";
    }

    // ──────────────────────────────────────────────────────────
    //  POST /admin/eligible-students/import — Parse file → preview
    // ──────────────────────────────────────────────────────────
    @PostMapping("/import")
    public String importFile(
            @RequestParam("examTarget") String examTarget,
            @RequestParam("file") MultipartFile file,
            HttpSession session, Model model, RedirectAttributes redirectAttributes) {

        Admin admin = getLoggedInAdmin(session);
        if (admin == null) return "redirect:/admin-login";
        addAdminAttributes(session, model);

        if (file == null || file.isEmpty()) {
            redirectAttributes.addFlashAttribute("uploadError", "Please select a file to upload.");
            return "redirect:/admin/eligible-students";
        }

        // Parse examTarget: "EXAM_5" or "PAPER_3"
        String examType = "EXAM";
        Long examId = null;
        try {
            if (examTarget.startsWith("PAPER_")) {
                examType = "PAPER";
                examId = Long.parseLong(examTarget.substring(6));
            } else if (examTarget.startsWith("EXAM_")) {
                examType = "EXAM";
                examId = Long.parseLong(examTarget.substring(5));
            } else {
                throw new IllegalArgumentException("Invalid exam target format");
            }
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("uploadError", "Invalid exam selection. Please try again.");
            return "redirect:/admin/eligible-students";
        }

        // Parse the uploaded file
        List<ParsedStudent> parsedStudents;
        try {
            parsedStudents = fileParserService.parseFile(file);
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("uploadError",
                "Failed to parse file: " + (e.getMessage() != null ? e.getMessage() : "Unknown error"));
            return "redirect:/admin/eligible-students";
        }

        if (parsedStudents == null || parsedStudents.isEmpty()) {
            redirectAttributes.addFlashAttribute("uploadError",
                "No student records found in the uploaded file. Please check the file format.");
            return "redirect:/admin/eligible-students";
        }

        // Determine exam display name
        String targetExamName = "Unknown Exam";
        if ("PAPER".equals(examType)) {
            Paper p = paperRepository.findById(examId).orElse(null);
            if (p != null) targetExamName = p.getSubject() + " (Sem " + p.getSemester() + ")";
        } else {
            Exam e = examRepository.findById(examId).orElse(null);
            if (e != null) targetExamName = e.getExamName() + " (Sem " + e.getSemester() + ")";
        }

        // Store in session for confirmation step
        session.setAttribute("previewParsedStudents", parsedStudents);
        session.setAttribute("previewExamId", examId);
        session.setAttribute("previewExamType", examType);
        session.setAttribute("previewExamName", targetExamName);
        session.setAttribute("previewFileName", file.getOriginalFilename());

        // Batch-load DB students to avoid N+1 queries and separate valid/invalid records
        Map<String, Student> studentMap = new HashMap<>();
        for (Student st : studentRepository.findAll()) {
            if (st != null && st.getEnrollmentNo() != null) {
                studentMap.put(st.getEnrollmentNo(), st);
            }
        }
        List<ParsedStudent> matchedStudents = new ArrayList<>();
        List<Map<String, String>> invalidRecords = new ArrayList<>();

        for (ParsedStudent ps : parsedStudents) {
            String enrollNo = ps.getEnrollmentNo();
            Student dbStudent = studentMap.get(enrollNo);
            if (dbStudent != null) {
                // Keep the division/roll from the uploaded file, but override name/semester from DB to ensure consistency
                ps.setStudentName(dbStudent.getStudentName());
                ps.setSemester(dbStudent.getSemester());
                matchedStudents.add(ps);
            } else {
                Map<String, String> invalid = new LinkedHashMap<>();
                invalid.put("enrollmentNo", enrollNo);
                invalid.put("studentName", ps.getStudentName());
                invalid.put("reason", "Student Not Found");
                invalidRecords.add(invalid);
            }
        }

        // Render preview mode
        addAdminAttributes(session, model);

        List<Exam> exams = examRepository.findAll();
        exams.sort((a, b) -> b.getId().compareTo(a.getId()));
        List<Paper> papers = paperRepository.findAll();
        papers.sort((a, b) -> b.getId().compareTo(a.getId()));
        model.addAttribute("exams", exams);
        model.addAttribute("papers", papers);

        model.addAttribute("reviewMode", true);
        model.addAttribute("matchedStudents", matchedStudents);
        model.addAttribute("invalidRecords", invalidRecords);
        model.addAttribute("totalRecords", parsedStudents.size());
        model.addAttribute("targetExamId", examId);
        model.addAttribute("targetExamType", examType);
        model.addAttribute("targetExamName", targetExamName);
        model.addAttribute("fileName", file.getOriginalFilename());

        Map<String, String> examNamesMap = new LinkedHashMap<>();
        for (Exam e : exams) {
            examNamesMap.put("EXAM_" + e.getId(),
                (e.getExamName() != null ? e.getExamName() : "Exam") +
                " (Sem " + (e.getSemester() != null ? e.getSemester() : "?") + ")");
        }
        for (Paper p : papers) {
            examNamesMap.put("PAPER_" + p.getId(),
                (p.getSubject() != null ? p.getSubject() : "Paper") +
                " (Sem " + (p.getSemester() != null ? p.getSemester() : "?") + ")");
        }
        model.addAttribute("examNamesMap", examNamesMap);
        model.addAttribute("auditLogs", auditLogRepository.findAllByOrderByUploadDateDesc());
        model.addAttribute("eligibilityList", Collections.emptyList());
        model.addAttribute("examSummaries", Collections.emptyList());

        return "admin/eligible_students";
    }

    // ──────────────────────────────────────────────────────────
    //  POST /admin/eligible-students/save — Confirm & persist list (AJAX JSON)
    // ──────────────────────────────────────────────────────────
    @PostMapping("/save")
    @ResponseBody
    @Transactional
    public ResponseEntity<String> saveEligibilityList(
            @RequestBody Map<String, Object> payload,
            HttpSession session) {

        Admin admin = getLoggedInAdmin(session);
        if (admin == null) return ResponseEntity.status(401).body("Unauthorized");

        if (payload.get("examId") == null) {
            return ResponseEntity.badRequest().body("Missing examId");
        }

        try {
            Long examId = Long.valueOf(payload.get("examId").toString().trim());
            String examType = payload.get("examType") != null ? payload.get("examType").toString().trim().toUpperCase() : "EXAM";
            if (!"EXAM".equals(examType) && !"PAPER".equals(examType)) {
                return ResponseEntity.badRequest().body("Invalid examType");
            }
            if (!canAccessTarget(admin, examId, examType)) {
                return ResponseEntity.status(403).body("Unauthorized to modify eligibility for this paper");
            }
            int invalidCount = payload.get("invalidCount") != null ? Integer.parseInt(payload.get("invalidCount").toString().trim()) : 0;

            @SuppressWarnings("unchecked")
            List<Map<String, String>> studentRecords = (List<Map<String, String>>) payload.get("students");
            if (studentRecords == null) studentRecords = new ArrayList<>();

            // Lock check: if exam is ACTIVE or ENDED, disallow modification
            String examStatus = getExamStatus(examId, examType);
            if ("ACTIVE".equals(examStatus) || "ENDED".equals(examStatus)) {
                return ResponseEntity.badRequest()
                    .body("Student eligibility list is locked because the examination has already started.");
            }

            // Replace existing records for this (examId, examType) atomically
            eligibleStudentRepository.deleteByExamIdAndExamType(examId, examType);

            Map<String, Student> studentMap = new HashMap<>();
            for (Student st : studentRepository.findAll()) {
                if (st != null && st.getEnrollmentNo() != null) {
                    studentMap.put(st.getEnrollmentNo(), st);
                }
            }

            LocalDateTime now = LocalDateTime.now();
            List<ExamEligibleStudent> toSave = new ArrayList<>();
            for (Map<String, String> rec : studentRecords) {
                String enrollmentNo = rec.getOrDefault("enrollmentNo", "").trim();
                if (enrollmentNo.isEmpty()) continue;
                String div = rec.getOrDefault("division", "A").trim();
                String roll = rec.getOrDefault("rollNo", "").trim();

                Student dbStudent = studentMap.get(enrollmentNo);
                if (dbStudent == null) continue;

                String formattedRollNo = StudentFileParserService.formatRollNo(div, roll);
                ExamEligibleStudent es = new ExamEligibleStudent(
                    examId, dbStudent.getId(), examType, enrollmentNo,
                    dbStudent.getStudentName(),
                    div, dbStudent.getSemester(),
                    formattedRollNo,
                    admin.getAdminName(), now
                );
                toSave.add(es);
            }
            eligibleStudentRepository.saveAll(toSave);

            // Retrieve file name from session
            String fileName = (String) session.getAttribute("previewFileName");
            if (fileName == null) fileName = "manual_upload.csv";

            // Save audit log
            EligibilityAuditLog log = new EligibilityAuditLog(
                examId, examType, fileName, now, admin.getAdminName(),
                toSave.size(), invalidCount
            );
            auditLogRepository.save(log);

            // Clear session preview
            session.removeAttribute("previewParsedStudents");
            session.removeAttribute("previewExamId");
            session.removeAttribute("previewExamType");
            session.removeAttribute("previewExamName");
            session.removeAttribute("previewFileName");

            return ResponseEntity.ok("success");
        } catch (NumberFormatException e) {
            return ResponseEntity.badRequest().body("Invalid numeric parameter");
        } catch (Exception e) {
            System.err.println("Error saving eligibility list: " + e.getMessage());
            return ResponseEntity.internalServerError()
                .body("Error saving eligibility list. Please try again.");
        }
    }

    // ──────────────────────────────────────────────────────────
    //  POST /admin/eligible-students/delete — Remove single record
    // ──────────────────────────────────────────────────────────
    @PostMapping("/delete")
    public String deleteRecord(
            @RequestParam("examId") Long examId,
            @RequestParam(value = "examType", required = false) String examTypeParam,
            @RequestParam("enrollmentNo") String enrollmentNo,
            HttpSession session, RedirectAttributes redirectAttributes) {

        Admin admin = getLoggedInAdmin(session);
        if (admin == null) return "redirect:/admin-login";

        String examType = (examTypeParam != null && !examTypeParam.isBlank()) ? examTypeParam.trim().toUpperCase() : getExamTypeForExamId(examId);
        if (!canAccessTarget(admin, examId, examType)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Unauthorized to modify this eligibility list.");
            return "redirect:/admin/eligible-students";
        }
        String examStatus = getExamStatus(examId, examType);

        if ("ACTIVE".equals(examStatus) || "ENDED".equals(examStatus)) {
            redirectAttributes.addFlashAttribute("errorMessage",
                "Student eligibility list is locked because the examination has already started.");
            return "redirect:/admin/eligible-students";
        }

        eligibleStudentRepository.deleteByExamIdAndExamTypeAndEnrollmentNo(examId, examType, enrollmentNo);

        // Update audit log last modified
        updateAuditLogModified(examId, examType);

        redirectAttributes.addFlashAttribute("successMessage",
            "Student " + enrollmentNo + " removed from eligibility list.");
        return "redirect:/admin/eligible-students";
    }

    // ──────────────────────────────────────────────────────────
    //  POST /admin/eligible-students/edit — Edit single record (AJAX)
    // ──────────────────────────────────────────────────────────
    @PostMapping("/edit")
    @ResponseBody
    public ResponseEntity<String> editRecord(
            @RequestParam("id") Long id,
            @RequestParam("studentName") String studentName,
            @RequestParam("division") String division,
            @RequestParam(value = "rollNo", defaultValue = "") String rollNo,
            HttpSession session) {

        Admin admin = getLoggedInAdmin(session);
        if (admin == null) return ResponseEntity.status(401).body("Unauthorized");

        ExamEligibleStudent rec = eligibleStudentRepository.findById(id).orElse(null);
        if (rec == null) return ResponseEntity.notFound().build();

        String examStatus = getExamStatus(rec.getExamId(), rec.getExamType());
        if (!canAccessTarget(admin, rec.getExamId(), rec.getExamType())) {
            return ResponseEntity.status(403).body("Unauthorized");
        }
        if ("ACTIVE".equals(examStatus) || "ENDED".equals(examStatus)) {
            return ResponseEntity.badRequest()
                .body("Student eligibility list is locked because the examination has already started.");
        }

        String formattedRollNo = StudentFileParserService.formatRollNo(division, rollNo);
        rec.setStudentName(studentName.trim());
        rec.setDivision(division.trim());
        rec.setRollNo(formattedRollNo);
        eligibleStudentRepository.save(rec);

        updateAuditLogModified(rec.getExamId(), rec.getExamType());

        return ResponseEntity.ok("updated");
    }

    // ──────────────────────────────────────────────────────────
    //  POST /admin/eligible-students/add-student — Add single student manually
    // ──────────────────────────────────────────────────────────
    @PostMapping("/add-student")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> addStudent(
            @RequestParam("examId") Long examId,
            @RequestParam("examType") String examType,
            @RequestParam("enrollmentNo") String enrollmentNo,
            @RequestParam(value = "studentName", defaultValue = "Unknown") String studentName,
            @RequestParam(value = "division", defaultValue = "A") String division,
            @RequestParam(value = "rollNo", defaultValue = "") String rollNo,
            HttpSession session) {

        Admin admin = getLoggedInAdmin(session);
        Map<String, Object> response = new LinkedHashMap<>();
        if (admin == null) {
            response.put("error", "Unauthorized");
            return ResponseEntity.status(401).body(response);
        }

        String normalizedType = examType != null ? examType.trim().toUpperCase() : "EXAM";
        if (!canAccessTarget(admin, examId, normalizedType)) {
            response.put("error", "Unauthorized to modify eligibility for this paper.");
            return ResponseEntity.status(403).body(response);
        }
        String examStatus = getExamStatus(examId, normalizedType);
        if ("ACTIVE".equals(examStatus) || "ENDED".equals(examStatus)) {
            response.put("error", "Student eligibility list is locked because the examination has already started.");
            return ResponseEntity.badRequest().body(response);
        }

        String trimmedEnrollment = enrollmentNo.trim();
        Student dbStudent = studentRepository.findByEnrollmentNo(trimmedEnrollment).orElse(null);
        if (dbStudent == null) {
            response.put("error", "Student Not Found in the main database.");
            return ResponseEntity.badRequest().body(response);
        }

        if (eligibleStudentRepository.existsByExamIdAndExamTypeAndEnrollmentNo(examId, normalizedType, trimmedEnrollment)) {
            response.put("error", "Student with enrollment number " + trimmedEnrollment + " is already in the eligibility list.");
            return ResponseEntity.badRequest().body(response);
        }

        String formattedRollNo = StudentFileParserService.formatRollNo(division, rollNo);
        ExamEligibleStudent rec = new ExamEligibleStudent(
            examId, dbStudent.getId(), normalizedType, trimmedEnrollment,
            dbStudent.getStudentName(), division.trim(), dbStudent.getSemester(), formattedRollNo,
            admin.getAdminName(), LocalDateTime.now()
        );
        ExamEligibleStudent saved = eligibleStudentRepository.save(rec);

        updateAuditLogModified(examId, normalizedType);

        response.put("id", saved.getId());
        response.put("enrollmentNo", saved.getEnrollmentNo());
        response.put("studentName", saved.getStudentName());
        response.put("division", saved.getDivision());
        response.put("rollNo", saved.getRollNo());
        return ResponseEntity.ok(response);
    }

    // ──────────────────────────────────────────────────────────
    //  POST /admin/eligible-students/clear-exam — Clear all records for an exam
    // ──────────────────────────────────────────────────────────
    @PostMapping("/clear-exam")
    public String clearExamList(
            @RequestParam("examId") Long examId,
            @RequestParam(value = "examType", required = false) String examTypeParam,
            HttpSession session, RedirectAttributes redirectAttributes) {

        Admin admin = getLoggedInAdmin(session);
        if (admin == null) return "redirect:/admin-login";

        String examType = (examTypeParam != null && !examTypeParam.isBlank()) ? examTypeParam.trim().toUpperCase() : getExamTypeForExamId(examId);
        if (!canAccessTarget(admin, examId, examType)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Unauthorized to modify this eligibility list.");
            return "redirect:/admin/eligible-students";
        }
        String examStatus = getExamStatus(examId, examType);

        if ("ACTIVE".equals(examStatus) || "ENDED".equals(examStatus)) {
            redirectAttributes.addFlashAttribute("errorMessage",
                "Student eligibility list is locked because the examination has already started.");
            return "redirect:/admin/eligible-students";
        }

        eligibleStudentRepository.deleteByExamIdAndExamType(examId, examType);
        redirectAttributes.addFlashAttribute("successMessage",
            "All eligible students cleared for Exam #" + examId + ".");
        return "redirect:/admin/eligible-students";
    }

    // ──────────────────────────────────────────────────────────
    //  GET /admin/eligible-students/download/{examId} — Download CSV
    // ──────────────────────────────────────────────────────────
    @GetMapping("/download/{examId}")
    public ResponseEntity<byte[]> downloadCsv(
            @PathVariable("examId") Long examId,
            @RequestParam(value = "examType", required = false) String examTypeParam,
            HttpSession session) {

        Admin admin = getLoggedInAdmin(session);
        if (admin == null) {
            return ResponseEntity.status(302).header(HttpHeaders.LOCATION, "/admin-login").build();
        }

        String examType = (examTypeParam != null && !examTypeParam.isBlank()) ? examTypeParam.trim().toUpperCase() : getExamTypeForExamId(examId);
        if (!canAccessTarget(admin, examId, examType)) {
            return ResponseEntity.status(403).build();
        }
        List<ExamEligibleStudent> records = eligibleStudentRepository.findByExamIdAndExamTypeOrderByStudentNameAsc(examId, examType);

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (PrintWriter writer = new PrintWriter(new OutputStreamWriter(baos, StandardCharsets.UTF_8))) {
            writer.println("Enrollment No,Student Name,Division,Roll No,Imported By,Imported At");
            for (ExamEligibleStudent rec : records) {
                String date = rec.getImportedAt() != null ? rec.getImportedAt().toString() : "";
                writer.printf("\"%s\",\"%s\",\"%s\",\"%s\",\"%s\",\"%s\"%n",
                    safe(rec.getEnrollmentNo()),
                    safe(rec.getStudentName()),
                    safe(rec.getDivision()),
                    safe(rec.getRollNo()),
                    safe(rec.getImportedBy()),
                    date);
            }
        }

        byte[] csvBytes = baos.toByteArray();
        String filename = "eligibility_list_exam_" + examId + ".csv";

        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
            .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
            .contentLength(csvBytes.length)
            .body(csvBytes);
    }

    // ──────────────────────────────────────────────────────────
    //  GET /admin/eligible-students/list/{examId} — AJAX: get students for an exam
    // ──────────────────────────────────────────────────────────
    @GetMapping("/list/{examId}")
    @ResponseBody
    public ResponseEntity<List<Map<String, Object>>> getStudentsForExam(
            @PathVariable("examId") Long examId,
            @RequestParam(value = "examType", required = false) String examTypeParam,
            HttpSession session) {

        Admin admin = getLoggedInAdmin(session);
        if (admin == null) return ResponseEntity.status(401).build();

        String examType = (examTypeParam != null && !examTypeParam.isBlank()) ? examTypeParam.trim().toUpperCase() : getExamTypeForExamId(examId);
        if (!canAccessTarget(admin, examId, examType)) {
            return ResponseEntity.status(403).build();
        }
        List<ExamEligibleStudent> records = eligibleStudentRepository.findByExamIdAndExamTypeOrderByStudentNameAsc(examId, examType);
        List<Map<String, Object>> result = records.stream().map(rec -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", rec.getId());
            m.put("enrollmentNo", rec.getEnrollmentNo());
            m.put("studentName", rec.getStudentName() != null ? rec.getStudentName() : "");
            m.put("division", rec.getDivision() != null ? rec.getDivision() : "");
            m.put("rollNo", rec.getRollNo() != null ? rec.getRollNo() : "");
            m.put("importedBy", rec.getImportedBy() != null ? rec.getImportedBy() : "");
            m.put("importedAt", rec.getImportedAt() != null ? rec.getImportedAt().toString() : "");
            return m;
        }).collect(Collectors.toList());

        return ResponseEntity.ok(result);
    }

    // ──────────────────────────────────────────────────────────
    //  Utility helpers
    // ──────────────────────────────────────────────────────────
    private String safe(String val) {
        return val != null ? val.replace("\"", "\"\"") : "";
    }

    private String getExamTypeForExamId(Long examId) {
        List<ExamEligibleStudent> recs = eligibleStudentRepository.findByExamId(examId);
        if (!recs.isEmpty()) return recs.get(0).getExamType();
        // Try to determine from repos
        if (examRepository.existsById(examId)) return "EXAM";
        if (paperRepository.existsById(examId)) return "PAPER";
        return "EXAM";
    }

    private String getExamStatus(Long examId, String examType) {
        if ("PAPER".equals(examType)) {
            Paper p = paperRepository.findById(examId).orElse(null);
            return p != null && p.getExamStatus() != null ? p.getExamStatus() : "DRAFT";
        } else {
            Exam e = examRepository.findById(examId).orElse(null);
            return e != null && e.getExamStatus() != null ? e.getExamStatus() : "DRAFT";
        }
    }

    private boolean canAccessTarget(Admin admin, Long examId, String examType) {
        if (admin == null || examId == null) return false;
        if ("PAPER".equals(examType)) {
            Paper p = paperRepository.findById(examId).orElse(null);
            return p != null && p.getAdmin() != null && admin.getId().equals(p.getAdmin().getId());
        }
        return true;
    }

    private void updateAuditLogModified(Long examId, String examType) {
        List<EligibilityAuditLog> logs = auditLogRepository.findByExamIdAndExamTypeOrderByUploadDateDesc(examId, examType);
        if (!logs.isEmpty()) {
            EligibilityAuditLog latest = logs.get(0);
            latest.setLastModifiedDate(LocalDateTime.now());
            latest.setTotalImported((int) eligibleStudentRepository.countByExamIdAndExamType(examId, examType));
            auditLogRepository.save(latest);
        }
    }
}
