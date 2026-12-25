package University.exam;

import University.exam.Entity.*;
import University.exam.controller.DrawingController;
import University.exam.controller.StudentExamRestController;
import University.exam.repository.*;
import University.exam.service.DrawingService;
import University.exam.service.StudentExamActivityService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.util.List;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ExamSecurityRegressionTests {
    private final ExamAttemptRepository attempts = mock(ExamAttemptRepository.class);
    private final SubmissionRepository submissions = mock(SubmissionRepository.class);
    private final QuestionRepository questions = mock(QuestionRepository.class);
    private final AnswerRepository answers = mock(AnswerRepository.class);
    private final DrawingService drawings = mock(DrawingService.class);
    private final StudentRepository students = mock(StudentRepository.class);
    private final StudentActiveSessionRepository sessions = mock(StudentActiveSessionRepository.class);
    private MockMvc mvc;
    private MockHttpSession session;
    private ExamAttempt attempt;
    private Submission submission;
    private Question examQuestion;
    private Question paperQuestion;

    @BeforeEach
    void setup() {
        Student owner = new Student();
        owner.setEnrollmentNo("owner");
        owner.setSemester("Semester 3");
        Exam exam = new Exam();
        exam.setId(100L);
        exam.setSemester("Semester 3");
        Paper paper = new Paper();
        paper.setId(200L);
        paper.setSemester("Semester 3");
        attempt = new ExamAttempt();
        attempt.setId(1L);
        attempt.setStudent(owner);
        attempt.setExam(exam);
        attempt.setStatus("Ongoing");
        submission = new Submission();
        submission.setId(2L);
        submission.setStudent(owner);
        submission.setPaper(paper);
        submission.setStatus("Ongoing");
        examQuestion = new Question();
        examQuestion.setId(10L);
        examQuestion.setExam(exam);
        examQuestion.setText("Exam question");
        examQuestion.setMarks(5.0);
        paperQuestion = new Question();
        paperQuestion.setId(20L);
        paperQuestion.setPaper(paper);
        paperQuestion.setText("Paper question");
        paperQuestion.setMarks(4.0);
        when(attempts.findById(1L)).thenReturn(Optional.of(attempt));
        when(submissions.findById(2L)).thenReturn(Optional.of(submission));
        when(questions.findById(10L)).thenReturn(Optional.of(examQuestion));
        when(questions.findById(20L)).thenReturn(Optional.of(paperQuestion));
        when(students.findByEnrollmentNo("owner")).thenReturn(Optional.of(owner));
        when(answers.save(any(Answer.class))).thenAnswer(invocation -> invocation.getArgument(0));
        session = new MockHttpSession();
        session.setAttribute("loggedInStudent", "owner");

        DrawingController drawing = new DrawingController();
        ReflectionTestUtils.setField(drawing, "drawingService", drawings);
        ReflectionTestUtils.setField(drawing, "answerRepository", answers);
        ReflectionTestUtils.setField(drawing, "examAttemptRepository", attempts);
        ReflectionTestUtils.setField(drawing, "submissionRepository", submissions);
        ReflectionTestUtils.setField(drawing, "questionRepository", questions);
        StudentExamRestController rest = new StudentExamRestController();
        ReflectionTestUtils.setField(rest, "examAttemptRepository", attempts);
        ReflectionTestUtils.setField(rest, "submissionRepository", submissions);
        ReflectionTestUtils.setField(rest, "questionRepository", questions);
        ReflectionTestUtils.setField(rest, "answerRepository", answers);
        ReflectionTestUtils.setField(rest, "studentRepository", students);
        ReflectionTestUtils.setField(rest, "studentActiveSessionRepository", sessions);
        ReflectionTestUtils.setField(rest, "studentExamActivityService", mock(StudentExamActivityService.class));
        mvc = MockMvcBuilders.standaloneSetup(drawing, rest).build();
    }

    private ResultActions send(String path, String body) throws Exception {
        return mvc.perform(post(path).session(session).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/answer/save", "/api/drawing/save", "/api/exam/submit"})
    void rejectsForeignExamAttemptBeforeAnyAnswerAccess(String path) throws Exception {
        session.setAttribute("loggedInStudent", "other-student");
        send(path, "{\"attemptId\":1,\"questionId\":10,\"answer\":\"overwrite\"}")
                .andExpect(status().isForbidden());
        verifyNoInteractions(answers, drawings);
        verify(attempts, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/answer/save", "/api/drawing/save", "/api/exam/submit"})
    void rejectsForeignPaperSubmissionBeforeAnyAnswerAccess(String path) throws Exception {
        session.setAttribute("loggedInStudent", "other-student");
        send(path, "{\"submissionId\":2,\"questionId\":20,\"answer\":\"overwrite\"}")
                .andExpect(status().isForbidden());
        verifyNoInteractions(answers, drawings);
        verify(submissions, never()).save(any());
    }

    @Test
    void rejectsForeignDrawingReadsForBothTypes() throws Exception {
        session.setAttribute("loggedInStudent", "other-student");
        mvc.perform(get("/api/drawing/get").session(session).param("attemptId", "1").param("questionId", "10"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/drawing/get").session(session).param("submissionId", "2").param("questionId", "20"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(answers, drawings);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/answer/save", "/api/drawing/save", "/api/exam/submit"})
    void rejectsAnonymousWrites(String path) throws Exception {
        session.removeAttribute("loggedInStudent");
        send(path, "{\"attemptId\":1,\"questionId\":10}").andExpect(status().isUnauthorized());
        verifyNoInteractions(answers, drawings);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/answer/save", "/api/drawing/save", "/api/exam/submit"})
    void rejectsMalformedMissingAndAmbiguousTargetIds(String path) throws Exception {
        for (String body : List.of("{}", "{\"attemptId\":\"bad\",\"questionId\":10}",
                "{\"attemptId\":1,\"submissionId\":2,\"questionId\":10}",
                "{\"attemptId\":-1,\"questionId\":10}",
                "{\"attemptId\":1.5,\"questionId\":10}")) {
            send(path, body).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(answers, drawings);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/answer/save", "/api/drawing/save"})
    void rejectsMissingUnknownAndForeignQuestions(String path) throws Exception {
        send(path, "{\"attemptId\":1}").andExpect(status().isBadRequest());
        send(path, "{\"attemptId\":1,\"questionId\":999}").andExpect(status().isNotFound());
        send(path, "{\"attemptId\":1,\"questionId\":20}").andExpect(status().isBadRequest());
        send(path, "{\"submissionId\":2,\"questionId\":10}").andExpect(status().isBadRequest());
        verifyNoInteractions(answers, drawings);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/answer/save", "/api/drawing/save", "/api/exam/submit"})
    void rejectsClosedRecordsWithoutClearingAnswers(String path) throws Exception {
        attempt.setStatus("Submitted");
        submission.setStatus("Checked");
        examQuestion.setPairId("or-pair");
        send(path, "{\"attemptId\":1,\"questionId\":10,\"answer\":\"new answer\"}")
                .andExpect(status().isConflict());
        send(path, "{\"submissionId\":2,\"questionId\":20}").andExpect(status().isConflict());
        verifyNoInteractions(answers, drawings);
    }

    @Test
    void rejectsBadTrackingBeforeClearingOrAnswer() throws Exception {
        examQuestion.setPairId("or-pair");
        send("/api/answer/save", "{\"attemptId\":1,\"questionId\":10,\"answer\":\"new\",\"remainingSeconds\":-1}")
                .andExpect(status().isBadRequest());
        send("/api/answer/save", "{\"attemptId\":1,\"questionId\":10,\"currentQuestionId\":20}")
                .andExpect(status().isBadRequest());
        verifyNoInteractions(answers);
    }

    @Test
    void validExamAndPaperAnswersStillSave() throws Exception {
        send("/api/answer/save", "{\"attemptId\":1,\"questionId\":10,\"answer\":\"exam answer\"}")
                .andExpect(status().isOk()).andExpect(content().string("{\"status\":\"saved\"}"));
        send("/api/answer/save", "{\"submissionId\":2,\"questionId\":20,\"answer\":\"paper answer\"}")
                .andExpect(status().isOk());
        verify(answers).save(argThat(a -> a.getExamAttempt() == attempt && "exam answer".equals(a.getStudentAnswer())));
        verify(answers).save(argThat(a -> a.getSubmission() == submission && "paper answer".equals(a.getStudentAnswer())));
    }

    @Test
    void validDrawingsStillSaveAndEmptyDrawingsStillLoad() throws Exception {
        send("/api/drawing/save", "{\"attemptId\":1,\"questionId\":10,\"canvasJson\":\"{}\"}")
                .andExpect(status().isOk());
        send("/api/drawing/save", "{\"submissionId\":2,\"questionId\":20,\"canvasJson\":\"{}\"}")
                .andExpect(status().isOk());
        verify(drawings, times(2)).saveDrawing(any(Answer.class), eq("{}"), eq(""));
        mvc.perform(get("/api/drawing/get").session(session).param("attemptId", "1").param("questionId", "10"))
                .andExpect(status().isOk()).andExpect(content().string("{}"));
    }

    @Test
    void validExamAndPaperSubmissionsStillComplete() throws Exception {
        when(questions.findByExamId(100L)).thenReturn(List.of(examQuestion));
        when(questions.findByPaperId(200L)).thenReturn(List.of(paperQuestion));
        send("/api/exam/submit", "{\"attemptId\":1}").andExpect(status().isOk());
        send("/api/exam/submit", "{\"submissionId\":2}").andExpect(status().isOk());
        assertEquals("Submitted", attempt.getStatus());
        assertNotNull(attempt.getEndTime());
        assertEquals("Submitted", submission.getStatus());
        verify(answers, times(2)).save(argThat(a -> "".equals(a.getStudentAnswer()) && Double.valueOf(0.0).equals(a.getMarksObtained())));
    }

    @Test
    void onlyClearsOrPartnersFromSameExam() throws Exception {
        examQuestion.setPairId("reused-pair");
        paperQuestion.setPairId("reused-pair");
        Question partner = new Question();
        partner.setId(11L);
        partner.setExam(attempt.getExam());
        Answer previous = new Answer();
        previous.setStudentAnswer("previous choice");
        when(questions.findByPairId("reused-pair")).thenReturn(List.of(examQuestion, partner, paperQuestion));
        when(answers.findFirstByExamAttemptIdAndQuestionIdOrderByUpdatedAtDesc(1L, 11L)).thenReturn(Optional.of(previous));
        send("/api/answer/save", "{\"attemptId\":1,\"questionId\":10,\"answer\":\"new choice\"}")
                .andExpect(status().isOk());
        assertEquals("", previous.getStudentAnswer());
        verify(answers, never()).findFirstByExamAttemptIdAndQuestionIdOrderByUpdatedAtDesc(1L, 20L);
    }
}
