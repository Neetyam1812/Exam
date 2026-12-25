package University.exam.controller;

import University.exam.Entity.*;
import University.exam.repository.*;
import University.exam.security.ExamAccess;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import jakarta.servlet.http.HttpSession;

import java.time.LocalDateTime;
import java.util.*;

@RestController
@RequestMapping("/api")
public class StudentExamRestController {

    @Autowired
    private ExamRepository examRepository;

    @Autowired
    private QuestionRepository questionRepository;

    @Autowired
    private ExamAttemptRepository examAttemptRepository;

    @Autowired
    private AnswerRepository answerRepository;

    @Autowired
    private SubmissionRepository submissionRepository;

    @Autowired
    private PaperRepository paperRepository;

    @Autowired
    private StudentRepository studentRepository;

    @Autowired
    private ExamPasteLogRepository examPasteLogRepository;

    @Autowired
    private StudentActiveSessionRepository studentActiveSessionRepository;

    @Autowired
    private ExamViolationRepository examViolationRepository;

    @Autowired
    private University.exam.service.StudentExamActivityService studentExamActivityService;

    @GetMapping("/exam/{id}/status")
    public ResponseEntity<?> getExamStatus(@PathVariable("id") Long id, @RequestParam(name = "type", required = false) String type) {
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
    public ResponseEntity<?> getExams() {
        return ResponseEntity.ok(examRepository.findAll());
    }

    @GetMapping("/exam/{id}")
    public ResponseEntity<?> getExamDetails(@PathVariable("id") Long id) {
        return examRepository.findById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/exam/{id}/questions")
    public ResponseEntity<?> getShuffledQuestions(@PathVariable("id") Long id, @RequestParam(name = "type", required = false) String type, HttpSession session) {
        String enrollmentNo = (String) session.getAttribute("loggedInStudent");
        if (enrollmentNo == null) return ResponseEntity.status(401).body("Unauthorized");

        Student student = studentRepository.findByEnrollmentNo(enrollmentNo).orElse(null);
        String studentSem = student != null ? student.getSemester() : "Semester 3";

        String examSem = "Semester 3";
        if ("paper".equals(type)) {
            Paper paper = paperRepository.findById(id).orElse(null);
            if (paper != null) examSem = paper.getSemester();
        } else {
            Exam exam = examRepository.findById(id).orElse(null);
            if (exam != null) examSem = exam.getSemester();
        }

        if (!Student.matchesSemester(studentSem, examSem)) {
            return ResponseEntity.status(403).body("Access Denied. This examination is not assigned to your semester.");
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
            Random rand = new Random(seed);
            Collections.shuffle(sections, rand);

            for (int i = 0; i < sections.size(); i++) {
                String assignedSectionName = originalSectionNames.get(i);
                List<Question> sectionList = sections.get(i);
                for (Question q : sectionList) {
                    Map<String, Object> map = new HashMap<>();
                    map.put("id", q.getId());
                    map.put("text", q.getText());
                    map.put("marks", q.getMarks());
                    map.put("questionGroup", assignedSectionName);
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
    @Transactional
    public ResponseEntity<?> saveAnswer(@RequestBody Map<String, Object> payload, HttpSession session) {
        String enrollmentNo = (String) session.getAttribute("loggedInStudent");
        if (enrollmentNo == null) return ResponseEntity.status(401).body("Unauthorized");

        Long attemptId = ExamAccess.id(payload, "attemptId", false);
        Long submissionId = ExamAccess.id(payload, "submissionId", false);
        Long questionId = ExamAccess.id(payload, "questionId", true);
        ExamAccess.singleTarget(attemptId, submissionId);
        Integer remainingSeconds = ExamAccess.nonNegativeInt(payload, "remainingSeconds");
        Integer currentSection = ExamAccess.nonNegativeInt(payload, "currentSection");
        Long currentQuestionId = ExamAccess.id(payload, "currentQuestionId", false);
        String answerText = payload.get("answer") != null ? payload.get("answer").toString() : "";

        // Complete all authorization and input checks BEFORE clearing an OR partner.
        ExamAttempt attempt = null;
        Submission submission = null;
        if (attemptId != null) {
            attempt = examAttemptRepository.findById(attemptId).orElse(null);
            if (attempt == null) return ResponseEntity.notFound().build();
            ExamAccess.owner(attempt.getStudent(), enrollmentNo);
            ExamAccess.writable(attempt.getStatus());
        } else {
            submission = submissionRepository.findById(submissionId).orElse(null);
            if (submission == null) return ResponseEntity.notFound().build();
            ExamAccess.owner(submission.getStudent(), enrollmentNo);
            ExamAccess.writable(submission.getStatus());
        }
        Question currentQuestion = questionRepository.findById(questionId).orElse(null);
        if (attempt != null) ExamAccess.question(currentQuestion, attempt);
        else ExamAccess.question(currentQuestion, submission);
        if (currentQuestionId != null) {
            Question trackingQuestion = questionRepository.findById(currentQuestionId).orElse(null);
            if (attempt != null) ExamAccess.question(trackingQuestion, attempt);
            else ExamAccess.question(trackingQuestion, submission);
        }

        if (currentQuestion.getPairId() != null && !currentQuestion.getPairId().isEmpty() && !answerText.trim().isEmpty()) {
            List<Question> partners = questionRepository.findByPairId(currentQuestion.getPairId());
            for (Question partner : partners) {
                if (!partner.getId().equals(questionId) && ExamAccess.samePaperOrExam(currentQuestion, partner)) {
                    Optional<Answer> partnerAnswer = attemptId != null
                            ? answerRepository.findFirstByExamAttemptIdAndQuestionIdOrderByUpdatedAtDesc(attemptId, partner.getId())
                            : answerRepository.findFirstBySubmissionIdAndQuestionIdOrderByUpdatedAtDesc(submissionId, partner.getId());
                    partnerAnswer.ifPresent(ans -> {
                        ans.setStudentAnswer("");
                        ans.setUpdatedAt(LocalDateTime.now());
                        answerRepository.save(ans);
                    });
                }
            }
        }

        Answer answer;
        if (attempt != null) {
            if (remainingSeconds != null) attempt.setRemainingTimeSeconds(remainingSeconds);
            if (currentSection != null) attempt.setLastActiveSection(currentSection);
            if (currentQuestionId != null) attempt.setLastActiveQuestionId(currentQuestionId);
            attempt.setLastSavedAt(LocalDateTime.now());
            examAttemptRepository.save(attempt);
            answer = answerRepository.findFirstByExamAttemptIdAndQuestionIdOrderByUpdatedAtDesc(attemptId, questionId)
                    .orElseGet(Answer::new);
            answer.setExamAttempt(attempt);
        } else {
            if (remainingSeconds != null) submission.setRemainingTimeSeconds(remainingSeconds);
            if (currentSection != null) submission.setLastActiveSection(currentSection);
            if (currentQuestionId != null) submission.setLastActiveQuestionId(currentQuestionId);
            submission.setLastSavedAt(LocalDateTime.now());
            submissionRepository.save(submission);
            answer = answerRepository.findFirstBySubmissionIdAndQuestionIdOrderByUpdatedAtDesc(submissionId, questionId)
                    .orElseGet(Answer::new);
            answer.setSubmission(submission);
        }
        answer.setQuestion(currentQuestion);
        answer.setQuestionText(currentQuestion.getText());
        answer.setMaxMarks(currentQuestion.getMarks() != null ? currentQuestion.getMarks() : 0.0);
        answer.setStudentAnswer(answerText);
        answer.setUpdatedAt(LocalDateTime.now());
        answerRepository.save(answer);
        return ResponseEntity.ok(Collections.singletonMap("status", "saved"));
    }

    @PostMapping("/exam/log-paste")
    public ResponseEntity<?> logPasteAttempt(@RequestBody Map<String, Object> payload, HttpSession session) {
        String enrollmentNo = (String) session.getAttribute("loggedInStudent");
        if (enrollmentNo == null) return ResponseEntity.status(401).body("Unauthorized");
        Long questionId = ExamAccess.id(payload, "questionId", false);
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
    @Transactional
    public ResponseEntity<?> submitExam(@RequestBody Map<String, Object> payload, HttpSession session) {
        String enrollmentNo = (String) session.getAttribute("loggedInStudent");
        if (enrollmentNo == null) return ResponseEntity.status(401).body("Unauthorized");
        Long attemptId = ExamAccess.id(payload, "attemptId", false);
        Long submissionId = ExamAccess.id(payload, "submissionId", false);
        ExamAccess.singleTarget(attemptId, submissionId);

        ExamAttempt attempt = null;
        Submission submission = null;
        String examSem;
        if (attemptId != null) {
            attempt = examAttemptRepository.findById(attemptId).orElse(null);
            if (attempt == null) return ResponseEntity.notFound().build();
            ExamAccess.owner(attempt.getStudent(), enrollmentNo);
            ExamAccess.writable(attempt.getStatus());
            if (attempt.getExam() == null) return ResponseEntity.badRequest().body("Invalid exam");
            examSem = attempt.getExam().getSemester();
        } else {
            submission = submissionRepository.findById(submissionId).orElse(null);
            if (submission == null) return ResponseEntity.notFound().build();
            ExamAccess.owner(submission.getStudent(), enrollmentNo);
            ExamAccess.writable(submission.getStatus());
            if (submission.getPaper() == null) return ResponseEntity.badRequest().body("Invalid paper");
            examSem = submission.getPaper().getSemester();
        }
        Student student = studentRepository.findByEnrollmentNo(enrollmentNo).orElse(null);
        if (student == null || !Student.matchesSemester(student.getSemester(), examSem)) {
            return ResponseEntity.status(403).body("Access Denied. This examination is not assigned to your semester.");
        }

        List<Question> questions = attempt != null
                ? questionRepository.findByExamId(attempt.getExam().getId())
                : questionRepository.findByPaperId(submission.getPaper().getId());
        List<Answer> existingAnswers = attempt != null
                ? answerRepository.findByExamAttemptId(attemptId)
                : answerRepository.findBySubmissionId(submissionId);
        Set<Long> answeredQuestionIds = new HashSet<>();
        if (existingAnswers != null) {
            for (Answer ans : existingAnswers) {
                if (ans.getQuestion() != null) answeredQuestionIds.add(ans.getQuestion().getId());
            }
        }
        if (questions != null) {
            for (Question q : questions) {
                if (!answeredQuestionIds.contains(q.getId())) {
                    Answer ans = new Answer();
                    ans.setExamAttempt(attempt);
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

        Long examId;
        if (attempt != null) {
            attempt.setStatus("Submitted");
            attempt.setEndTime(LocalDateTime.now());
            examAttemptRepository.save(attempt);
            examId = attempt.getExam().getId();
        } else {
            submission.setStatus("Submitted");
            submission.setSubmittedAt(LocalDateTime.now());
            submissionRepository.save(submission);
            examId = submission.getPaper().getId();
        }
        studentActiveSessionRepository.findByStudentIdAndStatus(enrollmentNo, "ACTIVE").ifPresent(activeSession -> {
            activeSession.setStatus("COMPLETED");
            activeSession.setLogoutTime(LocalDateTime.now());
            studentActiveSessionRepository.save(activeSession);
        });
        try {
            studentExamActivityService.updateActivity(enrollmentNo, examId, null, null, "00:00:00", "Submitted");
        } catch (Exception e) {
            System.err.println("Failed to update activity to Submitted: " + e.getMessage());
        }
        return ResponseEntity.ok(Collections.singletonMap("status", "submitted"));
    }
}
