package University.exam.service;

import University.exam.Entity.Result;
import University.exam.Entity.Student;
import University.exam.repository.StudentRepository;
import com.lowagie.text.*;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.List;

@Service
public class ResultPdfService {

    private final StudentRepository studentRepository;

    public ResultPdfService(StudentRepository studentRepository) {
        this.studentRepository = studentRepository;
    }

    public void generateResultPdf(HttpServletResponse response, List<Result> results, String subject, String semester, String division) throws IOException {
        // Use 36pt (0.5 inch) margins for a clean spreadsheet/marksheet export layout
        Document document = new Document(PageSize.A4, 36, 36, 36, 36);
        try {
        PdfWriter.getInstance(document, response.getOutputStream());

        document.open();

        // Determine dynamic marks header (e.g., Marks (50) or Marks (100))
        String marksHeader = "Marks";
        if (results != null && !results.isEmpty()) {
            Double tm = results.get(0).getTotalMarks();
            boolean uniformMax = true;
            if (tm != null) {
                for (Result r : results) {
                    if (r.getTotalMarks() == null || Double.compare(r.getTotalMarks(), tm) != 0) {
                        uniformMax = false;
                        break;
                    }
                }
                if (uniformMax) {
                    if (tm % 1 == 0) {
                        marksHeader = "Marks (" + tm.intValue() + ")";
                    } else {
                        marksHeader = "Marks (" + tm + ")";
                    }
                }
            }
        }

        // Table with 6 columns: Roll No, GR No, Student Name, Marks, Status, Remarks
        PdfPTable table = new PdfPTable(6);
        table.setWidthPercentage(100);
        table.setWidths(new float[]{1.2f, 2.0f, 3.8f, 1.5f, 2.0f, 3.0f});

        Font tableHeaderFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10);
        Font tableBodyFont = FontFactory.getFont(FontFactory.HELVETICA, 9);

        // Header cells
        String[] headers = {"Roll No", "GR No", "Student Name", marksHeader, "Status", "Remarks"};
        for (String header : headers) {
            PdfPCell cell = new PdfPCell(new Phrase(header, tableHeaderFont));
            cell.setBackgroundColor(new java.awt.Color(240, 240, 240));
            cell.setBorderColor(new java.awt.Color(180, 180, 180));
            cell.setBorderWidth(0.5f);
            cell.setPadding(6);
            cell.setHorizontalAlignment(Element.ALIGN_CENTER);
            cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            table.addCell(cell);
        }

        if (results != null) {
        for (Result r : results) {
            String rollNoStr = "-";
            if (r.getRollNo() != null) {
                String div = r.getDivision() != null ? r.getDivision().trim().toUpperCase() : "";
                rollNoStr = div + String.format("%02d", r.getRollNo());
            } else {
                Student student = null;
                if (r.getSubmission() != null) {
                    student = r.getSubmission().getStudent();
                }
                if (student == null && r.getEnrollmentNo() != null) {
                    student = studentRepository.findByEnrollmentNo(r.getEnrollmentNo()).orElse(null);
                }
                if (student != null && student.getRollNo() != null) {
                    String div = student.getDivision() != null ? student.getDivision().trim().toUpperCase() : "";
                    rollNoStr = div + String.format("%02d", student.getRollNo());
                }
            }

            String enrollNo = r.getEnrollmentNo() != null ? r.getEnrollmentNo() : "-";
            String sName = r.getStudentName() != null ? r.getStudentName().toUpperCase() : "-";

            String marksStr = "-";
            String statusStr = r.getResultStatus() != null ? r.getResultStatus() : "PENDING";
            String remarksStr = "";
            double total = r.getTotalMarks() != null ? r.getTotalMarks() : 100.0;
            String totalFormatted = (total % 1 == 0) ? String.valueOf((int) total) : String.valueOf(total);

            if ("TERMINATED".equalsIgnoreCase(statusStr)) {
                marksStr = "0 / " + totalFormatted;
                remarksStr = r.getTerminationReason() != null ? r.getTerminationReason() : "Exam terminated before submission.";
            } else if ("DISQUALIFIED".equalsIgnoreCase(statusStr)) {
                marksStr = "0 / " + totalFormatted;
                remarksStr = r.getTerminationReason() != null ? r.getTerminationReason() : "Exam terminated due to proctoring violation.";
            } else if ("ABSENT".equalsIgnoreCase(statusStr)) {
                marksStr = "0 / " + totalFormatted;
                remarksStr = "Absent from examination.";
            } else {
                double obtained = r.getObtainedMarks() != null ? r.getObtainedMarks() : 0.0;
                marksStr = ((obtained % 1 == 0) ? String.valueOf((int) obtained) : String.valueOf(obtained))
                        + " / " + totalFormatted;
                remarksStr = ("PASSED".equalsIgnoreCase(statusStr) || "PASS".equalsIgnoreCase(statusStr))
                        ? "Passed"
                        : (("FAILED".equalsIgnoreCase(statusStr) || "FAIL".equalsIgnoreCase(statusStr)) ? "Failed" : "");
            }

            // Cell 1: Roll No (Centered)
            PdfPCell cell = new PdfPCell(new Phrase(rollNoStr, tableBodyFont));
            cell.setBorderColor(new java.awt.Color(180, 180, 180));
            cell.setBorderWidth(0.5f);
            cell.setHorizontalAlignment(Element.ALIGN_CENTER);
            cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            cell.setPadding(5);
            table.addCell(cell);

            // Cell 2: GR No (Centered)
            cell = new PdfPCell(new Phrase(enrollNo, tableBodyFont));
            cell.setBorderColor(new java.awt.Color(180, 180, 180));
            cell.setBorderWidth(0.5f);
            cell.setHorizontalAlignment(Element.ALIGN_CENTER);
            cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            cell.setPadding(5);
            table.addCell(cell);

            // Cell 3: Student Name (Left-aligned)
            cell = new PdfPCell(new Phrase(sName, tableBodyFont));
            cell.setBorderColor(new java.awt.Color(180, 180, 180));
            cell.setBorderWidth(0.5f);
            cell.setHorizontalAlignment(Element.ALIGN_LEFT);
            cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            cell.setPadding(5);
            table.addCell(cell);

            // Cell 4: Marks (Centered)
            cell = new PdfPCell(new Phrase(marksStr, tableBodyFont));
            cell.setBorderColor(new java.awt.Color(180, 180, 180));
            cell.setBorderWidth(0.5f);
            cell.setHorizontalAlignment(Element.ALIGN_CENTER);
            cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            cell.setPadding(5);
            table.addCell(cell);

            // Cell 5: Status (Centered)
            cell = new PdfPCell(new Phrase(statusStr, tableBodyFont));
            cell.setBorderColor(new java.awt.Color(180, 180, 180));
            cell.setBorderWidth(0.5f);
            cell.setHorizontalAlignment(Element.ALIGN_CENTER);
            cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            cell.setPadding(5);
            table.addCell(cell);

            // Cell 6: Remarks (Left-aligned)
            cell = new PdfPCell(new Phrase(remarksStr, tableBodyFont));
            cell.setBorderColor(new java.awt.Color(180, 180, 180));
            cell.setBorderWidth(0.5f);
            cell.setHorizontalAlignment(Element.ALIGN_LEFT);
            cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            cell.setPadding(5);
            table.addCell(cell);
        }
        }

        document.add(table);
        } finally {
            if (document.isOpen()) {
                document.close();
            }
        }
    }
}
