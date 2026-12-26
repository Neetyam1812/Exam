package University.exam;

import University.exam.Entity.StudentActiveSession;
import University.exam.repository.StudentActiveSessionRepository;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;

import java.time.LocalDateTime;
import java.util.List;

@SpringBootApplication
public class ExamApplication {

	private final StudentActiveSessionRepository studentActiveSessionRepository;

	public ExamApplication(StudentActiveSessionRepository studentActiveSessionRepository) {
		this.studentActiveSessionRepository = studentActiveSessionRepository;
	}

	public static void main(String[] args) {
		SpringApplication.run(ExamApplication.class, args);
	}

	@EventListener(ApplicationReadyEvent.class)
	public void clearStaleActiveSessions() {
		try {
			List<StudentActiveSession> staleSessions = studentActiveSessionRepository.findByStatus("ACTIVE");
			if (staleSessions != null && !staleSessions.isEmpty()) {
				LocalDateTime now = LocalDateTime.now();
				for (StudentActiveSession session : staleSessions) {
					session.setStatus("COMPLETED");
					if (session.getLogoutTime() == null) {
						session.setLogoutTime(now);
					}
				}
				studentActiveSessionRepository.saveAll(staleSessions);
			}
		} catch (Exception e) {
			System.err.println("Failed to clean up stale active sessions on startup: " + e.getMessage());
		}
	}

}       