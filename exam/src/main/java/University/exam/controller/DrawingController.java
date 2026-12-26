package University.exam.controller;

import University.exam.Entity.Answer;
import University.exam.Entity.CanvasDataEntity;
import University.exam.Entity.ExamAttempt;
import University.exam.Entity.Question;
import University.exam.Entity.Submission;
import University.exam.repository.AnswerRepository;
import University.exam.repository.ExamAttemptRepository;
import University.exam.repository.QuestionRepository;
import University.exam.repository.SubmissionRepository;
import University.exam.service.DrawingService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import jakarta.servlet.http.HttpSession;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/drawing")
public class DrawingController {

    private final DrawingService drawingService;
    private final AnswerRepository answerRepository;
    private final ExamAttemptRepository examAttemptRepository;
    private final SubmissionRepository submissionRepository;
    private final QuestionRepository questionRepository;

    public DrawingController(
            DrawingService drawingService,
            AnswerRepository answerRepository,
            ExamAttemptRepository examAttemptRepository,
            SubmissionRepository submissionRepository,
            QuestionRepository questionRepository) {
        this.drawingService = drawingService;
        this.answerRepository = answerRepository;
        this.examAttemptRepository = examAttemptRepository;
        this.submissionRepository = submissionRepository;
        this.questionRepository = questionRepository;
    }

    @PostMapping("/save")
    public ResponseEntity<?> saveDrawing(@RequestBody Map<String, Object> payload, HttpSession session) {
        String enrollmentNo = (String) session.getAttribute("loggedInStudent");
        if (enrollmentNo == null) return ResponseEntity.status(401).body("Unauthorized");

        Long attemptId;
        Long submissionId;
        Long questionId;
        try {
            attemptId = payload.get("attemptId") != null && !payload.get("attemptId").toString().isBlank()
                    ? Long.valueOf(payload.get("attemptId").toString().trim()) : null;
            submissionId = payload.get("submissionId") != null && !payload.get("submissionId").toString().isBlank()
                    ? Long.valueOf(payload.get("submissionId").toString().trim()) : null;
            questionId = payload.get("questionId") != null && !payload.get("questionId").toString().isBlank()
                    ? Long.valueOf(payload.get("questionId").toString().trim()) : null;
        } catch (NumberFormatException e) {
            return ResponseEntity.badRequest().body("Invalid numeric ID");
        }
        String canvasJson = payload.get("canvasJson") != null ? payload.get("canvasJson").toString() : "";
        String canvasImage = payload.get("canvasImage") != null ? payload.get("canvasImage").toString() : "";

        if (questionId == null) {
            return ResponseEntity.badRequest().body("Missing Question ID");
        }
        Question question = questionRepository.findById(questionId).orElse(null);
        if (question == null) {
            return ResponseEntity.badRequest().body("Invalid Question ID");
        }

        // Find or create the corresponding Answer entity after verifying ownership and status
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
            if (attempt.getExam() == null || question.getExam() == null || !attempt.getExam().getId().equals(question.getExam().getId())) {
                return ResponseEntity.badRequest().body("Question does not belong to this exam");
            }
            answer = answerRepository.findFirstByExamAttemptIdAndQuestionIdOrderByUpdatedAtDesc(attemptId, questionId)
                    .orElseGet(() -> {
                        Answer a = new Answer();
                        a.setExamAttempt(attempt);
                        a.setQuestion(question);
                        a.setQuestionText(question.getText());
                        a.setMaxMarks(question.getMarks() != null ? question.getMarks() : 0.0);
                        a.setStudentAnswer("");
                        a.setUpdatedAt(LocalDateTime.now());
                        return answerRepository.save(a);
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
            if (submission.getPaper() == null || question.getPaper() == null || !submission.getPaper().getId().equals(question.getPaper().getId())) {
                return ResponseEntity.badRequest().body("Question does not belong to this paper");
            }
            answer = answerRepository.findFirstBySubmissionIdAndQuestionIdOrderByUpdatedAtDesc(submissionId, questionId)
                    .orElseGet(() -> {
                        Answer a = new Answer();
                        a.setSubmission(submission);
                        a.setQuestion(question);
                        a.setQuestionText(question.getText());
                        a.setMaxMarks(question.getMarks() != null ? question.getMarks() : 0.0);
                        a.setStudentAnswer("");
                        a.setUpdatedAt(LocalDateTime.now());
                        return answerRepository.save(a);
                    });
        } else {
            return ResponseEntity.badRequest().body("Missing Attempt/Submission ID");
        }

        drawingService.saveDrawing(answer, canvasJson, canvasImage);

        Map<String, String> response = new HashMap<>();
        response.put("status", "saved");
        return ResponseEntity.ok(response);
    }

    @GetMapping("/get")
    public ResponseEntity<?> getDrawing(
            @RequestParam(name = "attemptId", required = false) Long attemptId,
            @RequestParam(name = "submissionId", required = false) Long submissionId,
            @RequestParam("questionId") Long questionId,
            HttpSession session) {
        
        String enrollmentNo = (String) session.getAttribute("loggedInStudent");
        if (enrollmentNo == null) return ResponseEntity.status(401).body("Unauthorized");

        Optional<Answer> answerOpt = Optional.empty();
        if (attemptId != null) {
            ExamAttempt attempt = examAttemptRepository.findById(attemptId).orElse(null);
            if (attempt == null) return ResponseEntity.notFound().build();
            if (attempt.getStudent() == null || !enrollmentNo.equals(attempt.getStudent().getEnrollmentNo())) {
                return ResponseEntity.status(403).body("Forbidden");
            }
            answerOpt = answerRepository.findFirstByExamAttemptIdAndQuestionIdOrderByUpdatedAtDesc(attemptId, questionId);
        } else if (submissionId != null) {
            Submission submission = submissionRepository.findById(submissionId).orElse(null);
            if (submission == null) return ResponseEntity.notFound().build();
            if (submission.getStudent() == null || !enrollmentNo.equals(submission.getStudent().getEnrollmentNo())) {
                return ResponseEntity.status(403).body("Forbidden");
            }
            answerOpt = answerRepository.findFirstBySubmissionIdAndQuestionIdOrderByUpdatedAtDesc(submissionId, questionId);
        }

        if (answerOpt.isPresent()) {
            Optional<CanvasDataEntity> drawingOpt = drawingService.getDrawingByAnswerId(answerOpt.get().getId());
            if (drawingOpt.isPresent()) {
                CanvasDataEntity cd = drawingOpt.get();
                Map<String, String> response = new HashMap<>();
                response.put("canvasJson", cd.getCanvasJson());
                response.put("canvasImage", cd.getCanvasImage());
                return ResponseEntity.ok(response);
            }
        }

        return ResponseEntity.ok(Collections.emptyMap());
    }
}
