package University.exam.interceptor;

import University.exam.Entity.StudentActiveSession;
import University.exam.repository.StudentActiveSessionRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/** Runs before ActiveSessionInterceptor, including its resume/drawing exemptions. */
@Component
public class SessionValidityInterceptor implements HandlerInterceptor {
    private final StudentActiveSessionRepository sessions;

    public SessionValidityInterceptor(StudentActiveSessionRepository sessions) {
        this.sessions = sessions;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        HttpSession session = request.getSession(false);
        if (session == null) return true;
        String enrollmentNo = (String) session.getAttribute("loggedInStudent");
        if (enrollmentNo == null) return true;

        Optional<StudentActiveSession> registered = sessions.findBySessionId(session.getId());
        boolean terminated = registered.isPresent() && "TERMINATED".equals(registered.get().getStatus());
        Optional<StudentActiveSession> active = sessions.findByStudentIdAndStatus(enrollmentNo, "ACTIVE");
        boolean replaced = active.isPresent() && !session.getId().equals(active.get().getSessionId());
        if (!terminated && !replaced) return true;

        session.invalidate();
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (path.startsWith("/api/")) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json");
            response.getWriter().write("{\"error\":\"invalid_session\",\"message\":\"This session is no longer active. Please sign in again.\"}");
        } else {
            response.sendRedirect(request.getContextPath() + "/?error=" + (replaced ? "already_logged_in" : "session_terminated"));
        }
        return false;
    }
}
