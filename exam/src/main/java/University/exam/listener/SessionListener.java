package University.exam.listener;

import jakarta.servlet.http.HttpSessionEvent;
import jakarta.servlet.http.HttpSessionListener;
import org.springframework.stereotype.Component;
import University.exam.repository.StudentActiveSessionRepository;
import University.exam.Entity.StudentActiveSession;
import java.time.LocalDateTime;
import java.util.Optional;

@Component
public class SessionListener implements HttpSessionListener {

    private final StudentActiveSessionRepository sessionRepository;

    public SessionListener(StudentActiveSessionRepository sessionRepository) {
        this.sessionRepository = sessionRepository;
    }

    @Override
    public void sessionCreated(HttpSessionEvent se) {
        // No action needed on creation
    }

    @Override
    public void sessionDestroyed(HttpSessionEvent se) {
        String sessionId = se.getSession().getId();
        try {
            Optional<StudentActiveSession> activeSessionOpt = sessionRepository.findBySessionId(sessionId);
            if (activeSessionOpt.isPresent()) {
                StudentActiveSession activeSession = activeSessionOpt.get();
                // Mark ACTIVE session rows as COMPLETED instead of deleting audit/termination history
                if ("ACTIVE".equalsIgnoreCase(activeSession.getStatus())) {
                    activeSession.setStatus("COMPLETED");
                    activeSession.setLogoutTime(LocalDateTime.now());
                    sessionRepository.save(activeSession);
                }
                System.out.println("Session destroyed: " + sessionId + " for student: " + activeSession.getStudentId());
            }
        } catch (Exception e) {
            System.err.println("Error cleaning up session " + sessionId + ": " + e.getMessage());
        }
    }
}
