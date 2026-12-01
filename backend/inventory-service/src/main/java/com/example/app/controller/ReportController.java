package com.example.app.controller;

import com.example.app.dto.SpoilageReportResponse;
import com.example.app.service.ReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/reports")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reportService;

    @GetMapping("/spoilage")
    public ResponseEntity<SpoilageReportResponse> getSpoilageReport(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String supplier) {
        return ResponseEntity.ok(reportService.getSpoilageReport(search, supplier));
    }

    @GetMapping("/export-csv")
    public ResponseEntity<byte[]> exportCsv(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long machineId) {

        String csvContent = reportService.exportOrderCsv(from, to, machineId);
        byte[] csvBytes = csvContent.getBytes(StandardCharsets.UTF_8);

        String filename = String.format("orders_report_%s_to_%s.csv",
                from != null ? from : "start",
                to != null ? to : LocalDate.now());

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(csvBytes);
    }

    @GetMapping("/export-pdf")
    public ResponseEntity<byte[]> exportPdf(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long machineId) {

        byte[] pdfBytes = reportService.exportOrderPdf(from, to, machineId);
        String filename = String.format("orders_report_%s_to_%s.pdf",
                from != null ? from : "start",
                to != null ? to : LocalDate.now());

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdfBytes);
    }
}
