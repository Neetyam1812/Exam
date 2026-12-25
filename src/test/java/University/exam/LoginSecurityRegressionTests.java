package University.exam;

import University.exam.Entity.Admin;
import University.exam.Entity.Student;
import University.exam.Entity.StudentActiveSession;
import University.exam.controller.LoginController;
import University.exam.repository.*;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class LoginSecurityRegressionTests {
    private final AdminRepository admins = mock(AdminRepository.class);
    private final StudentRepository students = mock(StudentRepository.class);
    private final StudentActiveSessionRepository activeSessions = mock(StudentActiveSessionRepository.class);
    private final StudentLoginAttemptRepository loginAttempts = mock(StudentLoginAttemptRepository.class);
    private MockMvc mvc;
    private MockHttpSession session;

    @BeforeEach
    void setup() {
        LoginController controller = new LoginController();
        ReflectionTestUtils.setField(controller, "adminRepository", admins);
        ReflectionTestUtils.setField(controller, "studentRepository", students);
        ReflectionTestUtils.setField(controller, "studentActiveSessionRepository", activeSessions);
        ReflectionTestUtils.setField(controller, "studentLoginAttemptRepository", loginAttempts);
        mvc = MockMvcBuilders.standaloneSetup(controller).build();
        session = new MockHttpSession();
    }

    @Test
    void emptyDatabaseDoesNotCreateDefaultAdministrator() throws Exception {
        mvc.perform(post("/admin-login").session(session).param("adminName", "admin").param("password", "admin"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin-login?error=invalid_credentials"));
        verify(admins, never()).save(any());
        assertNull(session.getAttribute("loggedInAdmin"));
    }

    @Test
    void successfulAdminLoginRotatesSessionId() throws Exception {
        Admin admin = new Admin(null, "operator", "fixture-password", "test@example.invalid");
        when(admins.findByAdminNameIgnoreCase("operator")).thenReturn(List.of(admin));
        String oldId = session.getId();
        mvc.perform(post("/admin-login").session(session).param("adminName", "operator").param("password", "fixture-password"))
                .andExpect(redirectedUrl("/admin/dashboard"));
        assertNotEquals(oldId, session.getId());
        assertEquals("operator", session.getAttribute("loggedInAdmin"));
    }

    @Test
    void adminWithNullPasswordIsRejectedWithoutServerError() throws Exception {
        when(admins.findByAdminNameIgnoreCase("operator"))
                .thenReturn(List.of(new Admin(null, "operator", null, "test@example.invalid")));
        mvc.perform(post("/admin-login").session(session).param("adminName", "operator").param("password", "wrong"))
                .andExpect(redirectedUrl("/admin-login?error=invalid_credentials"));
    }

    @Test
    void failedAdminLoginDoesNotPrintEnteredOrStoredPasswords() throws Exception {
        when(admins.findByAdminNameIgnoreCase("operator"))
                .thenReturn(List.of(new Admin(null, "operator", "stored-fixture-secret", "test@example.invalid")));
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        PrintStream previous = System.out;
        try (PrintStream output = new PrintStream(captured, true, StandardCharsets.UTF_8)) {
            System.setOut(output);
            mvc.perform(post("/admin-login").session(session).param("adminName", "operator").param("password", "entered-fixture-secret"))
                    .andExpect(redirectedUrl("/admin-login?error=invalid_credentials"));
        } finally {
            System.setOut(previous);
        }
        String logs = captured.toString(StandardCharsets.UTF_8);
        assertFalse(logs.contains("stored-fixture-secret"));
        assertFalse(logs.contains("entered-fixture-secret"));
        verify(admins, never()).findAll();
    }

    @Test
    void successfulStudentLoginRegistersRotatedSessionId() throws Exception {
        Student student = new Student();
        student.setEnrollmentNo("owner");
        student.setPassword("fixture-password");
        when(students.findByEnrollmentNo("owner")).thenReturn(Optional.of(student));
        String oldId = session.getId();
        mvc.perform(post("/login").session(session).param("enrollmentNo", "owner").param("password", "fixture-password"))
                .andExpect(redirectedUrl("/student/rules"));
        assertNotEquals(oldId, session.getId());
        assertEquals("owner", session.getAttribute("loggedInStudent"));
        verify(activeSessions).save(argThat(saved -> session.getId().equals(saved.getSessionId())));
    }

    @Test
    void blockedStudentLoginDoesNotRotateOrReplaceActiveSession() throws Exception {
        Student student = new Student();
        student.setEnrollmentNo("owner");
        student.setPassword("fixture-password");
        when(students.findByEnrollmentNo("owner")).thenReturn(Optional.of(student));
        when(activeSessions.findByStudentIdAndStatus("owner", "ACTIVE"))
                .thenReturn(Optional.of(new StudentActiveSession("owner", "other-session")));
        String oldId = session.getId();
        mvc.perform(post("/login").session(session).param("enrollmentNo", "owner").param("password", "fixture-password"))
                .andExpect(redirectedUrl("/?error=already_logged_in"));
        assertEquals(oldId, session.getId());
        assertNull(session.getAttribute("loggedInStudent"));
        verify(activeSessions, never()).save(any());
    }
}
