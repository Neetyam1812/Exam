package University.exam.controller;

import University.exam.Entity.*;
import University.exam.repository.*;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import jakarta.servlet.http.HttpSession;

import java.time.LocalDateTime;
import java.util.*;

@RestController
@RequestMapping("/api")
public class StudentExamRestController {

    private final ExamRepository examRepository;
    private final QuestionRepository questionRepository;
    private final ExamAttemptRepository examAttemptRepository;
    private final AnswerRepository answerRepository;
    private final SubmissionRepository submissionRepository;
    private final PaperRepository paperRepository;
    private final StudentRepository studentRepository;
    private final ExamPasteLogRepository examPasteLogRepository;
    private final StudentActiveSessionRepository studentActiveSessionRepository;
    private final ExamViolationRepository examViolationRepository;
    private final University.exam.service.StudentExamActivityService studentExamActivityService;
    private final ExamEligibleStudentRepository examEligibleStudentRepository;

    public StudentExamRestController(
            ExamRepository examRepository,
            QuestionRepository questionRepository,
            ExamAttemptRepository examAttemptRepository,
            AnswerRepository answerRepository,
            SubmissionRepository submissionRepository,
            PaperRepository paperRepository,
            StudentRepository studentRepository,
            ExamPasteLogRepository examPasteLogRepository,
            StudentActiveSessionRepository studentActiveSessionRepository,
            ExamViolationRepository examViolationRepository,
            University.exam.service.StudentExamActivityService studentExamActivityService,
            ExamEligibleStudentRepository examEligibleStudentRepository) {
        this.examRepository = examRepository;
        this.questionRepository = questionRepository;
        this.examAttemptRepository = examAttemptRepository;
        this.answerRepository = answerRepository;
        this.submissionRepository = submissionRepository;
        this.paperRepository = paperRepository;
        this.studentRepository = studentRepository;
        this.examPasteLogRepository = examPasteLogRepository;
        this.studentActiveSessionRepository = studentActiveSessionRepository;
        this.examViolationRepository = examViolationRepository;
        this.studentExamActivityService = studentExamActivityService;
        this.examEligibleStudentRepository = examEligibleStudentRepository;
    }

    private boolean isAuthenticated(HttpSession session) {
        return session != null && (session.getAttribute("loggedInStudent") != null || session.getAttribute("loggedInAdmin") != null);
    }

    private Long parseLongParam(Object val) {
        if (val == null) return null;
        String s = val.toString().trim();
        return s.isEmpty() ? null : Long.valueOf(s);
    }

    private Integer parseIntParam(Object val) {
        if (val == null) return null;
        String s = val.toString().trim();
        return s.isEmpty() ? null : Integer.valueOf(s);
    }

    @GetMapping("/exam/{id}/status")
    public ResponseEntity<?> getExamStatus(@PathVariable("id") Long id, @RequestParam(name = "type", required = false) String type, HttpSession session) {
        if (!isAuthenticated(session)) return ResponseEntity.status(401).body("Unauthorized");
        String status = "DRAFT";
        if ("exam".equals(type)) {
            Optional<Exam> examOpt = examRepository.findById(id);
            if (examOpt.isPresent()) {
                status = examOpt.get().getExamStatus();
            }
        } else {
            Optional<Paper> paperOpt = paperRepository.findById(id);
            if (paperOpt.isPresent()) {
                status = paperOpt.get().getExamStatus();
            } else {
                Optional<Exam> examOpt = examRepository.findById(id);
                if (examOpt.isPresent()) {
                    status = examOpt.get().getExamStatus();
                }
            }
        }
        if (status == null) status = "DRAFT";
        Map<String, String> response = new HashMap<>();
        response.put("status", status);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/exams")
    public ResponseEntity<?> getExams(HttpSession session) {
        if (!isAuthenticated(session)) return ResponseEntity.status(401).body("Unauthorized");
        return ResponseEntity.ok(examRepository.findAll());
    }


    @GetMapping("/exam/{id}")
    public ResponseEntity<?> getExamDetails(@PathVariable("id") Long id, HttpSession session) {
        if (!isAuthenticated(session)) return ResponseEntity.status(401).body("Unauthorized");
        return examRepository.findById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/exam/{id}/questions")
    public ResponseEntity<?> getShuffledQuestions(@PathVariable("id") Long id, @RequestParam(name = "type", required = false) String type, HttpSession session) {
        String enrollmentNo = (String) session.getAttribute("loggedInStudent");
        if (enrollmentNo == null) return ResponseEntity.status(401).body("Unauthorized");

        Student student = studentRepository.findByEnrollmentNo(enrollmentNo).orElse(null);
        if (student == null) return ResponseEntity.status(401).body("Unauthorized");
        String studentSem = student.getSemester();

        String examSem;
        String examStatus;
        String examType = "paper".equals(type) ? "PAPER" : "EXAM";
        if ("paper".equals(type)) {
            Paper paper = paperRepository.findById(id).orElse(null);
            if (paper == null) return ResponseEntity.notFound().build();
            examSem = paper.getSemester();
            examStatus = paper.getExamStatus();
        } else {
            Exam exam = examRepository.findById(id).orElse(null);
            if (exam == null) return ResponseEntity.notFound().build();
            examSem = exam.getSemester();
            examStatus = exam.getExamStatus();
        }

        if (!Student.matchesSemester(studentSem, examSem)) {
            return ResponseEntity.status(403).body("Access Denied. This examination is not assigned to your semester.");
        }

        if (!"ACTIVE".equals(examStatus) && !"PUBLISHED".equals(examStatus)) {
            return ResponseEntity.status(403).body("This examination is not currently available.");
        }

        long eligibleCount = examEligibleStudentRepository.countByExamIdAndExamType(id, examType);
        if (eligibleCount > 0 && !examEligibleStudentRepository.existsByExamIdAndExamTypeAndEnrollmentNo(id, examType, enrollmentNo)) {
            return ResponseEntity.status(403).body("Access Denied. You are not eligible for this examination.");
        }

        List<Question> questions = "paper".equals(type) ? 
            questionRepository.findByPaperId(id) : questionRepository.findByExamId(id);
        
        System.out.println("API Request - Type: " + type + ", ID: " + id + ", Questions Found: " + (questions != null ? questions.size() : 0));

        if (questions == null || questions.isEmpty()) {
            return ResponseEntity.ok(Collections.emptyList());
        }

        long seed = (enrollmentNo.hashCode() * 31L) + id;

        List<Map<String, Object>> result = new ArrayList<>();

        if (seed != 0) {
            // Group by dynamic questionGroup and preserve order of appearance initially
            List<String> originalSectionNames = new ArrayList<>();
            Map<String, List<Question>> groupedQuestions = new LinkedHashMap<>();
            
            for (Question q : questions) {
                String group = q.getQuestionGroup() != null ? q.getQuestionGroup() : "Q1";
                if (!groupedQuestions.containsKey(group)) {
                    originalSectionNames.add(group);
                }
                groupedQuestions.computeIfAbsent(group, k -> new ArrayList<>()).add(q);
            }
            
            List<List<Question>> sections = new ArrayList<>();
            for (String groupName : originalSectionNames) {
                sections.add(new ArrayList<>(groupedQuestions.get(groupName)));
            }
            
            // Shuffle sections (blocks) as a whole unit
            Random rand = new Random(seed);
            Collections.shuffle(sections, rand);
            
            // Map the shuffled questions to the original section names (fixed names, shifted content)
            for (int i = 0; i < sections.size(); i++) {
                String assignedSectionName = originalSectionNames.get(i);
                List<Question> sectionList = sections.get(i);
                
                for (Question q : sectionList) {
                    Map<String, Object> map = new HashMap<>();
                    map.put("id", q.getId());
                    map.put("text", q.getText());
                    map.put("marks", q.getMarks());
                    map.put("questionGroup", assignedSectionName); // Reassigned fixed section name
                    map.put("isOptional", q.isOptional());
                    
                    if ("paper".equals(type)) {
                        submissionRepository.findByStudentEnrollmentNoAndPaperId(enrollmentNo, id)
                            .flatMap(sub -> answerRepository.findFirstBySubmissionIdAndQuestionIdOrderByUpdatedAtDesc(sub.getId(), q.getId()))
                            .ifPresent(ans -> map.put("savedAnswer", ans.getStudentAnswer()));
                    } else {
                        examAttemptRepository.findByStudentEnrollmentNoAndExamId(enrollmentNo, id)
                            .flatMap(attempt -> answerRepository.findFirstByExamAttemptIdAndQuestionIdOrderByUpdatedAtDesc(attempt.getId(), q.getId()))
                            .ifPresent(ans -> map.put("savedAnswer", ans.getStudentAnswer()));
                    }
                    result.add(map);
                }
            }
        } else {
            // No seed or shuffle disabled - return original section names
            for (Question q : questions) {
                Map<String, Object> map = new HashMap<>();
                map.put("id", q.getId());
                map.put("text", q.getText());
                map.put("marks", q.getMarks());
                map.put("questionGroup", q.getQuestionGroup());
                map.put("isOptional", q.isOptional());
                
                if ("paper".equals(type)) {
                    submissionRepository.findByStudentEnrollmentNoAndPaperId(enrollmentNo, id)
                        .flatMap(sub -> answerRepository.findFirstBySubmissionIdAndQuestionIdOrderByUpdatedAtDesc(sub.getId(), q.getId()))
                        .ifPresent(ans -> map.put("savedAnswer", ans.getStudentAnswer()));
                } else {
                    examAttemptRepository.findByStudentEnrollmentNoAndExamId(enrollmentNo, id)
                        .flatMap(attempt -> answerRepository.findFirstByExamAttemptIdAndQuestionIdOrderByUpdatedAtDesc(attempt.getId(), q.getId()))
                        .ifPresent(ans -> map.put("savedAnswer", ans.getStudentAnswer()));
                }
                result.add(map);
            }
        }

        return ResponseEntity.ok(result);
    }

    @PostMapping("/answer/save")
    public ResponseEntity<?> saveAnswer(@RequestBody Map<String, Object> payload, HttpSession session) {
        String enrollmentNo = (String) session.getAttribute("loggedInStudent");
        if (enrollmentNo == null) return ResponseEntity.status(401).body("Unauthorized");

        Long attemptId;
        Long submissionId;
        Long questionId;
        Integer currentSection;
        Long currentQuestionId;
        try {
            attemptId = parseLongParam(payload.get("attemptId"));
            submissionId = parseLongParam(payload.get("submissionId"));
            questionId = parseLongParam(payload.get("questionId"));
            currentSection = parseIntParam(payload.get("currentSection"));
            currentQuestionId = parseLongParam(payload.get("currentQuestionId"));
        } catch (NumberFormatException e) {
            return ResponseEntity.badRequest().body("Invalid numeric parameter");
        }

        if (questionId == null) {
            return ResponseEntity.badRequest().body("Missing questionId");
        }
        String answerText = payload.get("answer") != null ? payload.get("answer").toString() : "";

        Question question = questionRepository.findById(questionId).orElse(null);
        if (question == null) {
            return ResponseEntity.badRequest().body("Invalid questionId");
        }

        Answer answer;
        if (attemptId != null) {
            ExamAttempt attempt = examAttemptRepository.findById(attemptId).orElse(null);
            if (attempt == null) return ResponseEntity.badRequest().body("Invalid attempt");
            if (attempt.getStudent() == null || !enrollmentNo.equals(attempt.getStudent().getEnrollmentNo())) {
                return ResponseEntity.status(403).body("Forbidden");
            }
            if (!"Ongoing".equals(attempt.getStatus())) {
                return ResponseEntity.badRequest().body("Attempt is not ongoing");
            }
            if (attempt.getExam() == null || "ENDED".equals(attempt.getExam().getExamStatus())) {
                return ResponseEntity.badRequest().body("Exam has ended");
            }
            if (question.getExam() == null || !attempt.getExam().getId().equals(question.getExam().getId())) {
                return ResponseEntity.badRequest().body("Question does not belong to this exam");
            }

            // OR Question Logic (runs only AFTER ownership, status, and question membership checks)
            if (question.getPairId() != null && !question.getPairId().isEmpty() && !answerText.trim().isEmpty()) {
                List<Question> partners = questionRepository.findByPairIdAndExamId(question.getPairId(), attempt.getExam().getId());
                for (Question partner : partners) {
                    if (!partner.getId().equals(questionId)) {
                        answerRepository.findFirstByExamAttemptIdAndQuestionIdOrderByUpdatedAtDesc(attemptId, partner.getId())
                            .ifPresent(ans -> {
                                ans.setStudentAnswer("");
                                ans.setUpdatedAt(LocalDateTime.now());
                                answerRepository.save(ans);
                            });
                    }
                }
            }

            if (currentSection != null) attempt.setLastActiveSection(currentSection);
            if (currentQuestionId != null) attempt.setLastActiveQuestionId(currentQuestionId);
            attempt.setLastSavedAt(LocalDateTime.now());
            examAttemptRepository.save(attempt);

            answer = answerRepository.findFirstByExamAttemptIdAndQuestionIdOrderByUpdatedAtDesc(attemptId, questionId)
                    .orElseGet(() -> {
                        Answer a = new Answer();
                        a.setExamAttempt(attempt);
                        a.setQuestion(question);
                        a.setQuestionText(question.getText());
                        a.setMaxMarks(question.getMarks() != null ? question.getMarks() : 0.0);
                        return a;
                    });
        } else if (submissionId != null) {
            Submission submission = submissionRepository.findById(submissionId).orElse(null);
            if (submission == null) return ResponseEntity.badRequest().body("Invalid submission");
            if (submission.getStudent() == null || !enrollmentNo.equals(submission.getStudent().getEnrollmentNo())) {
                return ResponseEntity.status(403).body("Forbidden");
            }
            if (!"Ongoing".equals(submission.getStatus())) {
                return ResponseEntity.badRequest().body("Submission is not ongoing");
            }
            if (submission.getPaper() == null || "ENDED".equals(submission.getPaper().getExamStatus())) {
                return ResponseEntity.badRequest().body("Exam has ended");
            }
            if (question.getPaper() == null || !submission.getPaper().getId().equals(question.getPaper().getId())) {
                return ResponseEntity.badRequest().body("Question does not belong to this paper");
            }

            // OR Question Logic (runs only AFTER ownership, status, and question membership checks)
            if (question.getPairId() != null && !question.getPairId().isEmpty() && !answerText.trim().isEmpty()) {
                List<Question> partners = questionRepository.findByPairIdAndPaperId(question.getPairId(), submission.getPaper().getId());
                for (Question partner : partners) {
                    if (!partner.getId().equals(questionId)) {
                        answerRepository.findFirstBySubmissionIdAndQuestionIdOrderByUpdatedAtDesc(submissionId, partner.getId())
                            .ifPresent(ans -> {
                                ans.setStudentAnswer("");
                                ans.setUpdatedAt(LocalDateTime.now());
                                answerRepository.save(ans);
                            });
                    }
                }
            }

            if (currentSection != null) submission.setLastActiveSection(currentSection);
            if (currentQuestionId != null) submission.setLastActiveQuestionId(currentQuestionId);
            submission.setLastSavedAt(LocalDateTime.now());
            submissionRepository.save(submission);

            answer = answerRepository.findFirstBySubmissionIdAndQuestionIdOrderByUpdatedAtDesc(submissionId, questionId)
                    .orElseGet(() -> {
                        Answer a = new Answer();
                        a.setSubmission(submission);
                        a.setQuestion(question);
                        a.setQuestionText(question.getText());
                        a.setMaxMarks(question.getMarks() != null ? question.getMarks() : 0.0);
                        return a;
                    });
        } else {
            return ResponseEntity.badRequest().body("Missing ID");
        }

        answer.setStudentAnswer(answerText);
        answer.setUpdatedAt(LocalDateTime.now());
        answerRepository.save(answer);

        return ResponseEntity.ok(Collections.singletonMap("status", "saved"));
    }

    @PostMapping("/exam/log-paste")
    public ResponseEntity<?> logPasteAttempt(@RequestBody Map<String, Object> payload, HttpSession session) {
        String enrollmentNo = (String) session.getAttribute("loggedInStudent");
        if (enrollmentNo == null) return ResponseEntity.status(401).body("Unauthorized");

        Long questionId = payload.get("questionId") != null ? Long.valueOf(payload.get("questionId").toString()) : null;
        String pasteAttempt = payload.get("pasteAttempt") != null ? payload.get("pasteAttempt").toString() : "";
        String sourceType = payload.get("sourceType") != null ? payload.get("sourceType").toString() : "";

        ExamPasteLog log = new ExamPasteLog(enrollmentNo, questionId, LocalDateTime.now(), pasteAttempt, sourceType);
        examPasteLogRepository.save(log);

        return ResponseEntity.ok(Collections.singletonMap("status", "logged"));
    }

    @PostMapping("/exam/log-violation")
    public ResponseEntity<?> logViolation(@RequestBody Map<String, Object> payload, HttpSession session) {
        String enrollmentNo = (String) session.getAttribute("loggedInStudent");
        if (enrollmentNo == null) return ResponseEntity.status(401).body("Unauthorized");

        String eventType = payload.get("eventType") != null ? payload.get("eventType").toString() : "UNKNOWN";
        Long examId = (Long) session.getAttribute("currentExamId");
        String type = (String) session.getAttribute("currentExamType");

        ExamViolation violation = new ExamViolation(enrollmentNo, LocalDateTime.now(), eventType, examId, type);
        examViolationRepository.save(violation);

        return ResponseEntity.ok(Collections.singletonMap("status", "logged"));
    }

    @PostMapping("/exam/submit")
    public ResponseEntity<?> submitExam(@RequestBody Map<String, Object> payload, HttpSession session) {
        String enrollmentNo = (String) session.getAttribute("loggedInStudent");
        if (enrollmentNo == null) return ResponseEntity.status(401).body("Unauthorized");

        Long attemptId;
        Long submissionId;
        try {
            attemptId = parseLongParam(payload.get("attemptId"));
            submissionId = parseLongParam(payload.get("submissionId"));
        } catch (NumberFormatException e) {
            return ResponseEntity.badRequest().body("Invalid numeric parameter");
        }

        Student student = studentRepository.findByEnrollmentNo(enrollmentNo).orElse(null);
        if (student == null) return ResponseEntity.status(401).body("Unauthorized");
        String studentSem = student.getSemester();

        if (attemptId != null) {
            ExamAttempt attempt = examAttemptRepository.findById(attemptId).orElse(null);
            if (attempt == null) return ResponseEntity.badRequest().body("Invalid attempt");
            if (attempt.getStudent() == null || !enrollmentNo.equals(attempt.getStudent().getEnrollmentNo())) {
                return ResponseEntity.status(403).body("Forbidden");
            }
            if (attempt.getExam() != null && !Student.matchesSemester(studentSem, attempt.getExam().getSemester())) {
                return ResponseEntity.status(403).body("Access Denied. This examination is not assigned to your semester.");
            }
            if (!"Ongoing".equals(attempt.getStatus())) {
                return ResponseEntity.badRequest().body("Attempt is not ongoing");
            }
            {
                // Auto-create missing/skipped Answers with 0 marks
                if (attempt.getExam() != null) {
                    List<Question> questions = questionRepository.findByExamId(attempt.getExam().getId());
                    List<Answer> existingAnswers = answerRepository.findByExamAttemptId(attemptId);
                    Set<Long> answeredQuestionIds = new java.util.HashSet<>();
                    if (existingAnswers != null) {
                        for (Answer ans : existingAnswers) {
                            if (ans.getQuestion() != null) {
                                answeredQuestionIds.add(ans.getQuestion().getId());
                            }
                        }
                    }
                    if (questions != null) {
                        for (Question q : questions) {
                            if (!answeredQuestionIds.contains(q.getId())) {
                                Answer ans = new Answer();
                                ans.setExamAttempt(attempt);
                                ans.setQuestion(q);
                                ans.setQuestionText(q.getText());
                                ans.setStudentAnswer("");
                                ans.setMaxMarks(q.getMarks() != null ? q.getMarks() : 0.0);
                                ans.setMarksObtained(0.0);
                                ans.setUpdatedAt(LocalDateTime.now());
                                answerRepository.save(ans);
                            }
                        }
                    }
                }
                
                attempt.setStatus("Submitted");
                attempt.setEndTime(LocalDateTime.now());
                examAttemptRepository.save(attempt);

                studentActiveSessionRepository.findByStudentIdAndStatus(enrollmentNo, "ACTIVE").ifPresent(activeSession -> {
                    activeSession.setStatus("COMPLETED");
                    activeSession.setLogoutTime(LocalDateTime.now());
                    studentActiveSessionRepository.save(activeSession);
                });

                try {
                    studentExamActivityService.updateActivity(enrollmentNo, attempt.getExam() != null ? attempt.getExam().getId() : null, null, null, "00:00:00", "Submitted");
                } catch (Exception e) {
                    System.err.println("Failed to update activity to Submitted: " + e.getMessage());
                }

                return ResponseEntity.ok(Collections.singletonMap("status", "submitted"));
            }
        } else if (submissionId != null) {
            Submission submission = submissionRepository.findById(submissionId).orElse(null);
            if (submission == null) return ResponseEntity.badRequest().body("Invalid submission");
            if (submission.getStudent() == null || !enrollmentNo.equals(submission.getStudent().getEnrollmentNo())) {
                return ResponseEntity.status(403).body("Forbidden");
            }
            if (submission.getPaper() != null && !Student.matchesSemester(studentSem, submission.getPaper().getSemester())) {
                return ResponseEntity.status(403).body("Access Denied. This examination is not assigned to your semester.");
            }
            if (!"Ongoing".equals(submission.getStatus())) {
                return ResponseEntity.badRequest().body("Submission is not ongoing");
            }
            {
                // Auto-create missing/skipped Answers with 0 marks
                if (submission.getPaper() != null) {
                    List<Question> questions = questionRepository.findByPaperId(submission.getPaper().getId());
                    List<Answer> existingAnswers = answerRepository.findBySubmissionId(submissionId);
                    Set<Long> answeredQuestionIds = new java.util.HashSet<>();
                    if (existingAnswers != null) {
                        for (Answer ans : existingAnswers) {
                            if (ans.getQuestion() != null) {
                                answeredQuestionIds.add(ans.getQuestion().getId());
                            }
                        }
                    }
                    if (questions != null) {
                        for (Question q : questions) {
                            if (!answeredQuestionIds.contains(q.getId())) {
                                Answer ans = new Answer();
                                ans.setSubmission(submission);
                                ans.setQuestion(q);
                                ans.setQuestionText(q.getText());
                                ans.setStudentAnswer("");
                                ans.setMaxMarks(q.getMarks() != null ? q.getMarks() : 0.0);
                                ans.setMarksObtained(0.0);
                                ans.setUpdatedAt(LocalDateTime.now());
                                answerRepository.save(ans);
                            }
                        }
                    }
                }

                submission.setStatus("Submitted");
                submission.setSubmittedAt(LocalDateTime.now());
                submissionRepository.save(submission);

                studentActiveSessionRepository.findByStudentIdAndStatus(enrollmentNo, "ACTIVE").ifPresent(activeSession -> {
                    activeSession.setStatus("COMPLETED");
                    activeSession.setLogoutTime(LocalDateTime.now());
                    studentActiveSessionRepository.save(activeSession);
                });

                try {
                    studentExamActivityService.updateActivity(enrollmentNo, submission.getPaper() != null ? submission.getPaper().getId() : null, null, null, "00:00:00", "Submitted");
                } catch (Exception e) {
                    System.err.println("Failed to update activity to Submitted: " + e.getMessage());
                }

                return ResponseEntity.ok(Collections.singletonMap("status", "submitted"));
            }
        }
        
        return ResponseEntity.badRequest().body("Invalid or already submitted");
    }
}
