package University.exam.interceptor;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import University.exam.Entity.StudentActiveSession;
import University.exam.repository.StudentActiveSessionRepository;
import University.exam.service.StudentExamActivityService;

import java.time.LocalDateTime;
import java.util.Optional;

@Component
public class ActiveSessionInterceptor implements HandlerInterceptor {

    private final StudentActiveSessionRepository studentActiveSessionRepository;
    private final University.exam.repository.ExamAttemptRepository examAttemptRepository;
    private final University.exam.repository.SubmissionRepository submissionRepository;
    private final StudentExamActivityService studentExamActivityService;

    public ActiveSessionInterceptor(
            StudentActiveSessionRepository studentActiveSessionRepository,
            University.exam.repository.ExamAttemptRepository examAttemptRepository,
            University.exam.repository.SubmissionRepository submissionRepository,
            StudentExamActivityService studentExamActivityService) {
        this.studentActiveSessionRepository = studentActiveSessionRepository;
        this.examAttemptRepository = examAttemptRepository;
        this.submissionRepository = submissionRepository;
        this.studentExamActivityService = studentExamActivityService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return true;
        }

        String enrollmentNo = (String) session.getAttribute("loggedInStudent");
        if (enrollmentNo == null) {
            return true;
        }

        // Auto-register/refresh exam activity
        try {
            Long currentExamId = (Long) session.getAttribute("currentExamId");
            String statusToSet = (currentExamId == null) ? "LoggedInNotStarted" : null;
            studentExamActivityService.updateActivity(enrollmentNo, currentExamId, null, null, null, statusToSet);
        } catch (Exception e) {
            System.err.println("Failed to update student activity in interceptor: " + e.getMessage());
        }

        String uri = request.getRequestURI();
        String ctx = request.getContextPath() != null ? request.getContextPath() : "";
        String path = (ctx.isEmpty() || !uri.startsWith(ctx)) ? uri : uri.substring(ctx.length());
        boolean isLogout = "/student/logout".equals(path) || "/logout".equals(path);
        boolean isResume = "/student/exam/resume".equals(path);
        boolean isPostExamView = "/student/exam/feedback".equals(path) || "/student/exam/result-summary".equals(path);

        if (isLogout) {
            return true;
        }

        // Enforce terminated-session check immediately so manually terminated sessions cannot auto-resurrect
        Optional<StudentActiveSession> currentSessionRecord = studentActiveSessionRepository.findBySessionId(session.getId());
        if (currentSessionRecord.isPresent() && "TERMINATED".equalsIgnoreCase(currentSessionRecord.get().getStatus())) {
            session.invalidate();
            if (path.startsWith("/api/")) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setContentType("application/json");
                response.getWriter().write("{\"error\": \"session_terminated\", \"message\": \"Your session has been terminated by an administrator.\"}");
            } else {
                response.sendRedirect(ctx + "/?error=session_terminated");
            }
            return false;
        }

        if (isResume || isPostExamView) {
            if (isResume) {
                studentActiveSessionRepository.findByStudentIdAndStatus(enrollmentNo, "ACTIVE").ifPresent(activeSession -> {
                    if (activeSession.getSessionId().equals(session.getId())) {
                        activeSession.setLastActivity(LocalDateTime.now());
                        studentActiveSessionRepository.save(activeSession);
                    }
                });
            }
            return true;
        }

        // Find ongoing attempts/submissions
        University.exam.Entity.ExamAttempt ongoingAttempt = null;
        java.util.List<University.exam.Entity.ExamAttempt> attempts = examAttemptRepository.findByStudentEnrollmentNo(enrollmentNo);
        if (attempts != null) {
            for (University.exam.Entity.ExamAttempt a : attempts) {
                if ("Ongoing".equals(a.getStatus())) {
                    ongoingAttempt = a;
                    break;
                }
            }
        }

        University.exam.Entity.Submission ongoingSubmission = null;
        java.util.List<University.exam.Entity.Submission> submissions = submissionRepository.findByStudentEnrollmentNo(enrollmentNo);
        if (submissions != null) {
            for (University.exam.Entity.Submission s : submissions) {
                if ("Ongoing".equals(s.getStatus())) {
                    ongoingSubmission = s;
                    break;
                }
            }
        }

        if (ongoingAttempt != null || ongoingSubmission != null) {
            boolean isPaused = ongoingAttempt != null
                    ? Boolean.TRUE.equals(ongoingAttempt.getIsPaused())
                    : (ongoingSubmission != null && Boolean.TRUE.equals(ongoingSubmission.getIsPaused()));
            if (isPaused) {
                if (path.startsWith("/api/")) {
                    response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                    response.setContentType("application/json");
                    response.getWriter().write("{\"status\": \"paused\"}");
                } else {
                    response.sendRedirect(ctx + "/student/exam/resume");
                }
                return false;
            }

            // Check for inactivity/offline gap since last request
            Optional<StudentActiveSession> activeSessionOpt = 
                studentActiveSessionRepository.findByStudentIdAndStatus(enrollmentNo, "ACTIVE");

            if (activeSessionOpt.isPresent()) {
                StudentActiveSession activeSession = activeSessionOpt.get();
                if (activeSession.getSessionId().equals(session.getId())) {
                    LocalDateTime lastAct = activeSession.getLastActivity();
                    if (lastAct != null) {
                        long gap = java.time.Duration.between(lastAct, LocalDateTime.now()).getSeconds();
                        if (gap > 15) {
                            if (ongoingAttempt != null) {
                                ongoingAttempt.setIsPaused(true);
                                ongoingAttempt.setPausedAt(lastAct);
                                ongoingAttempt.setPauseCount((ongoingAttempt.getPauseCount() != null ? ongoingAttempt.getPauseCount() : 0) + 1);
                                
                                long totalSeconds = (ongoingAttempt.getExam() != null && ongoingAttempt.getExam().getExamDuration() != null)
                                        ? ongoingAttempt.getExam().getExamDuration() * 60L : 3600L;
                                long elapsed = ongoingAttempt.getStartTime() != null
                                        ? java.time.Duration.between(ongoingAttempt.getStartTime(), lastAct).getSeconds() : 0L;
                                int remaining = (int) Math.max(0, totalSeconds - elapsed);
                                ongoingAttempt.setRemainingTimeSeconds(remaining);
                                
                                examAttemptRepository.save(ongoingAttempt);
                            } else if (ongoingSubmission != null) {
                                ongoingSubmission.setIsPaused(true);
                                ongoingSubmission.setPausedAt(lastAct);
                                ongoingSubmission.setPauseCount((ongoingSubmission.getPauseCount() != null ? ongoingSubmission.getPauseCount() : 0) + 1);

                                long totalSeconds = (ongoingSubmission.getPaper() != null && ongoingSubmission.getPaper().getExamDuration() != null)
                                        ? ongoingSubmission.getPaper().getExamDuration() * 60L : 7200L;
                                long elapsed = ongoingSubmission.getSubmittedAt() != null
                                        ? java.time.Duration.between(ongoingSubmission.getSubmittedAt(), lastAct).getSeconds() : 0L;
                                int remaining = (int) Math.max(0, totalSeconds - elapsed);
                                ongoingSubmission.setRemainingTimeSeconds(remaining);

                                submissionRepository.save(ongoingSubmission);
                            }
                            
                            if (path.startsWith("/api/")) {
                                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                                response.setContentType("application/json");
                                response.getWriter().write("{\"status\": \"paused\"}");
                            } else {
                                response.sendRedirect(ctx + "/student/exam/resume");
                            }
                            return false;
                        }
                    }
                }
            }
        }

        Optional<StudentActiveSession> activeSessionOpt = 
            studentActiveSessionRepository.findByStudentIdAndStatus(enrollmentNo, "ACTIVE");

        if (activeSessionOpt.isPresent()) {
            StudentActiveSession activeSession = activeSessionOpt.get();
            // If the registered session ID does not match the current HTTP session, block the request
            if (!activeSession.getSessionId().equals(session.getId())) {
                // Invalidate current HTTP session
                session.invalidate();
                
                if (uri != null && uri.contains("/api/")) {
                    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                    response.setContentType("application/json");
                    response.getWriter().write("{\"error\": \"already_logged_in\", \"message\": \"This student account is already active on another device.\"}");
                } else {
                    response.sendRedirect(request.getContextPath() + "/?error=already_logged_in");
                }
                return false;
            } else {
                // Session matches: update last activity timestamp
                activeSession.setLastActivity(LocalDateTime.now());
                studentActiveSessionRepository.save(activeSession);
            }
        } else {
            // No active session record exists in the database for this student:
            // Clean up any existing session record with the same session ID to prevent unique constraint violation
            studentActiveSessionRepository.findBySessionId(session.getId()).ifPresent(s -> {
                studentActiveSessionRepository.delete(s);
                studentActiveSessionRepository.flush();
            });

            // Register a new active session for the current student and session ID
            StudentActiveSession newSession = new StudentActiveSession(enrollmentNo, session.getId());
            studentActiveSessionRepository.save(newSession);
        }

        return true;
    }
}
