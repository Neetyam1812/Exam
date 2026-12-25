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
import University.exam.security.ExamAccess;
import University.exam.service.DrawingService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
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

    @Autowired
    private DrawingService drawingService;

    @Autowired
    private AnswerRepository answerRepository;

    @Autowired
    private ExamAttemptRepository examAttemptRepository;

    @Autowired
    private SubmissionRepository submissionRepository;

    @Autowired
    private QuestionRepository questionRepository;

    @PostMapping("/save")
    @Transactional
    public ResponseEntity<?> saveDrawing(@RequestBody Map<String, Object> payload, HttpSession session) {
        String enrollmentNo = (String) session.getAttribute("loggedInStudent");
        if (enrollmentNo == null) return ResponseEntity.status(401).body("Unauthorized");

        Long attemptId = ExamAccess.id(payload, "attemptId", false);
        Long submissionId = ExamAccess.id(payload, "submissionId", false);
        Long questionId = ExamAccess.id(payload, "questionId", true);
        ExamAccess.singleTarget(attemptId, submissionId);
        String canvasJson = payload.get("canvasJson") != null ? payload.get("canvasJson").toString() : "";
        String canvasImage = payload.get("canvasImage") != null ? payload.get("canvasImage").toString() : "";

        // Authorize the parent and question before reading or creating any answer.
        Answer answer;
        if (attemptId != null) {
            ExamAttempt attempt = examAttemptRepository.findById(attemptId).orElse(null);
            if (attempt == null) return ResponseEntity.notFound().build();
            ExamAccess.owner(attempt.getStudent(), enrollmentNo);
            ExamAccess.writable(attempt.getStatus());
            Question question = questionRepository.findById(questionId).orElse(null);
            ExamAccess.question(question, attempt);
            answer = answerRepository.findFirstByExamAttemptIdAndQuestionIdOrderByUpdatedAtDesc(attemptId, questionId)
                    .orElseGet(() -> newAnswer(attempt, null, question));
        } else {
            Submission submission = submissionRepository.findById(submissionId).orElse(null);
            if (submission == null) return ResponseEntity.notFound().build();
            ExamAccess.owner(submission.getStudent(), enrollmentNo);
            ExamAccess.writable(submission.getStatus());
            Question question = questionRepository.findById(questionId).orElse(null);
            ExamAccess.question(question, submission);
            answer = answerRepository.findFirstBySubmissionIdAndQuestionIdOrderByUpdatedAtDesc(submissionId, questionId)
                    .orElseGet(() -> newAnswer(null, submission, question));
        }

        drawingService.saveDrawing(answer, canvasJson, canvasImage);
        return ResponseEntity.ok(Collections.singletonMap("status", "saved"));
    }

    private Answer newAnswer(ExamAttempt attempt, Submission submission, Question question) {
        Answer answer = new Answer();
        answer.setExamAttempt(attempt);
        answer.setSubmission(submission);
        answer.setQuestion(question);
        answer.setQuestionText(question.getText());
        answer.setMaxMarks(question.getMarks() != null ? question.getMarks() : 0.0);
        answer.setStudentAnswer("");
        answer.setUpdatedAt(LocalDateTime.now());
        return answerRepository.save(answer);
    }

    @GetMapping("/get")
    public ResponseEntity<?> getDrawing(
            @RequestParam(name = "attemptId", required = false) Long attemptId,
            @RequestParam(name = "submissionId", required = false) Long submissionId,
            @RequestParam("questionId") Long questionId,
            HttpSession session) {
        String enrollmentNo = (String) session.getAttribute("loggedInStudent");
        if (enrollmentNo == null) return ResponseEntity.status(401).body("Unauthorized");
        ExamAccess.singleTarget(attemptId, submissionId);
        if (questionId == null || questionId <= 0) return ResponseEntity.badRequest().body("Invalid questionId");

        Optional<Answer> answerOpt;
        if (attemptId != null) {
            ExamAttempt attempt = examAttemptRepository.findById(attemptId).orElse(null);
            if (attempt == null) return ResponseEntity.notFound().build();
            ExamAccess.owner(attempt.getStudent(), enrollmentNo);
            ExamAccess.question(questionRepository.findById(questionId).orElse(null), attempt);
            answerOpt = answerRepository.findFirstByExamAttemptIdAndQuestionIdOrderByUpdatedAtDesc(attemptId, questionId);
        } else {
            Submission submission = submissionRepository.findById(submissionId).orElse(null);
            if (submission == null) return ResponseEntity.notFound().build();
            ExamAccess.owner(submission.getStudent(), enrollmentNo);
            ExamAccess.question(questionRepository.findById(questionId).orElse(null), submission);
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
