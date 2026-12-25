package University.exam;

import University.exam.Entity.StudentActiveSession;
import University.exam.interceptor.ActiveSessionInterceptor;
import University.exam.interceptor.SessionValidityInterceptor;
import University.exam.repository.StudentActiveSessionRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.handler.MappedInterceptor;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SessionValidityRegressionTests {
    private final StudentActiveSessionRepository repository = mock(StudentActiveSessionRepository.class);
    private final SessionValidityInterceptor guard = new SessionValidityInterceptor(repository);

    private MockHttpServletRequest request(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("loggedInStudent", "owner");
        request.setSession(session);
        return request;
    }

    @Test
    void terminatedSessionCannotUseDrawingSaveOrRegisterAgain() throws Exception {
        MockHttpServletRequest request = request("/api/drawing/save");
        MockHttpSession session = (MockHttpSession) request.getSession();
        StudentActiveSession record = new StudentActiveSession("owner", session.getId());
        record.setStatus("TERMINATED");
        when(repository.findBySessionId(session.getId())).thenReturn(Optional.of(record));
        MockHttpServletResponse response = new MockHttpServletResponse();
        assertFalse(guard.preHandle(request, response, new Object()));
        assertEquals(401, response.getStatus());
        assertEquals("application/json", response.getContentType());
        assertTrue(session.isInvalid());
        verify(repository, never()).save(any());
        verify(repository, never()).delete(any());
    }

    @Test
    void replacedSessionCannotBypassCheckOnResumeRoute() throws Exception {
        MockHttpServletRequest request = request("/student/exam/resume");
        StudentActiveSession other = new StudentActiveSession("owner", "other-session");
        when(repository.findByStudentIdAndStatus("owner", "ACTIVE")).thenReturn(Optional.of(other));
        MockHttpServletResponse response = new MockHttpServletResponse();
        assertFalse(guard.preHandle(request, response, new Object()));
        assertEquals("/?error=already_logged_in", response.getRedirectedUrl());
        verify(repository, never()).save(any());
    }

    @Test
    void replacedDrawingSessionReceivesJsonEvenUnderContextPath() throws Exception {
        MockHttpServletRequest request = request("/exam-app/api/drawing/save");
        request.setContextPath("/exam-app");
        when(repository.findByStudentIdAndStatus("owner", "ACTIVE"))
                .thenReturn(Optional.of(new StudentActiveSession("owner", "other-session")));
        MockHttpServletResponse response = new MockHttpServletResponse();
        assertFalse(guard.preHandle(request, response, new Object()));
        assertEquals(401, response.getStatus());
        assertTrue(response.getContentAsString().contains("invalid_session"));
    }

    @Test
    void matchingActiveSessionPassesWithoutChangingItsHistory() throws Exception {
        MockHttpServletRequest request = request("/api/drawing/save");
        StudentActiveSession record = new StudentActiveSession("owner", request.getSession().getId());
        record.setStatus("ACTIVE");
        when(repository.findBySessionId(record.getSessionId())).thenReturn(Optional.of(record));
        when(repository.findByStudentIdAndStatus("owner", "ACTIVE")).thenReturn(Optional.of(record));
        assertTrue(guard.preHandle(request, new MockHttpServletResponse(), new Object()));
        verify(repository, never()).save(any());
        assertEquals("owner", request.getSession().getAttribute("loggedInStudent"));
    }

    @Test
    void anonymousRequestsRemainTheResponsibilityOfEndpointAuthentication() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/student/rules");
        assertTrue(guard.preHandle(request, new MockHttpServletResponse(), new Object()));
        assertNull(request.getSession(false));
        verifyNoInteractions(repository);
    }

    @Test
    void realWebConfigurationRegistersRevocationCheckFirst() {
        WebConfig config = new WebConfig();
        ActiveSessionInterceptor activity = mock(ActiveSessionInterceptor.class);
        ReflectionTestUtils.setField(config, "sessionValidityInterceptor", guard);
        ReflectionTestUtils.setField(config, "activeSessionInterceptor", activity);
        InterceptorRegistry registry = new InterceptorRegistry();
        config.addInterceptors(registry);
        List<?> interceptors = ReflectionTestUtils.invokeMethod(registry, "getInterceptors");
        assertNotNull(interceptors);
        assertEquals(2, interceptors.size());
        assertSame(guard, ((MappedInterceptor) interceptors.get(0)).getInterceptor());
        assertSame(activity, ((MappedInterceptor) interceptors.get(1)).getInterceptor());
    }
}
