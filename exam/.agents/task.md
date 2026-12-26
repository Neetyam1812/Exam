# TODO List - Disable Exam Termination & Enable Proctoring Logs

- [x] Add `exam.security.tabTermination=false` to `application.properties`
- [x] Create `ExamViolation.java` JPA entity
- [x] Create `ExamViolationRepository.java` interface
- [x] Add violation logging REST endpoint in `StudentExamRestController.java`
- [x] Inject configuration and update controller models/methods in `StudentExamController.java`
- [x] Update `exam_section.html` to load configuration and log/continue on violations
- [x] Update `AdminSessionController.java` to fetch/calculate violations for the sessions list and detail modal
- [x] Update `sessions.html` to display violation counts and last event time, plus add the Proctoring Violations tab
- [x] Verify the project builds and runs correctly
