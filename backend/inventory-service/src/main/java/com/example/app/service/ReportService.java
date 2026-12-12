package com.example.app.service;

import com.example.app.dto.SpoilageReportResponse;
import com.example.app.entity.FruitBatch;
import com.example.app.entity.Order;
import com.example.app.repository.FruitBatchRepository;
import com.example.app.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ReportService {

    private final OrderRepository orderRepository;
    private final FruitBatchRepository fruitBatchRepository;

    @Transactional(readOnly = true)
    public SpoilageReportResponse getSpoilageReport(String search, String supplier) {
        LocalDate today = LocalDate.now();
        List<FruitBatch> expiredBatches = fruitBatchRepository.findExpiredBatchesWithRemainingStock(today);

        String normalizedSearch = search != null ? search.trim().toLowerCase() : "";
        String normalizedSupplier = supplier != null ? supplier.trim().toLowerCase() : "";

        List<SpoilageReportResponse.BatchItem> items = new ArrayList<>();
        BigDecimal totalLossAmount = BigDecimal.ZERO;
        long totalSpoiledQuantity = 0;
        long totalImportedAcrossExpired = 0;

        Map<String, ProductAccumulator> grouped = new LinkedHashMap<>();

        for (FruitBatch batch : expiredBatches) {
            if (batch.getQuantityRemaining() <= 0) {
                continue;
            }
            String productName = batch.getProduct().getName();
            String supplierName = batch.getSupplier() != null && !batch.getSupplier().isBlank()
                    ? batch.getSupplier()
                    : "Chưa cập nhật";

            if (!normalizedSearch.isEmpty()) {
                boolean matches = batch.getBatchCode().toLowerCase().contains(normalizedSearch)
                        || productName.toLowerCase().contains(normalizedSearch)
                        || supplierName.toLowerCase().contains(normalizedSearch);
                if (!matches) {
                    continue;
                }
            }
            if (!normalizedSupplier.isEmpty() && !supplierName.toLowerCase().contains(normalizedSupplier)) {
                continue;
            }

            int spoiledQty = batch.getQuantityRemaining();
            int importedQty = batch.getQuantityImported();
            BigDecimal unitCost = batch.getUnitCost() != null ? batch.getUnitCost() : BigDecimal.ZERO;
            BigDecimal batchLoss = unitCost.multiply(BigDecimal.valueOf(spoiledQty));
            double rate = importedQty > 0 ? round2((spoiledQty * 100.0) / importedQty) : 0.0;
            long daysOverdue = Math.max(0L, ChronoUnit.DAYS.between(batch.getExpiryDate(), today));

            items.add(new SpoilageReportResponse.BatchItem(
                    batch.getId(),
                    batch.getProduct().getId(),
                    productName,
                    batch.getBatchCode(),
                    supplierName,
                    batch.getImportDate(),
                    batch.getExpiryDate(),
                    importedQty,
                    spoiledQty,
                    unitCost,
                    batchLoss,
                    rate,
                    daysOverdue
            ));

            totalLossAmount = totalLossAmount.add(batchLoss);
            totalSpoiledQuantity += spoiledQty;
            totalImportedAcrossExpired += importedQty;

            ProductAccumulator acc = grouped.computeIfAbsent(productName, k -> new ProductAccumulator());
            acc.spoiledQty += spoiledQty;
            acc.importedQty += importedQty;
            acc.totalLoss = acc.totalLoss.add(batchLoss);
        }

        double averageRate = totalImportedAcrossExpired > 0
                ? round2((totalSpoiledQuantity * 100.0) / totalImportedAcrossExpired)
                : 0.0;

        List<SpoilageReportResponse.ProductDistribution> distribution = grouped.entrySet().stream()
                .map(entry -> {
                    ProductAccumulator acc = entry.getValue();
                    double lossRate = acc.importedQty > 0 ? round2((acc.spoiledQty * 100.0) / acc.importedQty) : 0.0;
                    return new SpoilageReportResponse.ProductDistribution(
                            entry.getKey(),
                            acc.spoiledQty,
                            acc.totalLoss,
                            lossRate
                    );
                })
                .toList();

        return new SpoilageReportResponse(
                new SpoilageReportResponse.Summary(
                        totalLossAmount,
                        totalSpoiledQuantity,
                        items.size(),
                        averageRate
                ),
                items,
                distribution
        );
    }

    @Transactional(readOnly = true)
    public String exportOrderCsv(LocalDate fromDate, LocalDate toDate) {
        return exportOrderCsv(fromDate, toDate, null);
    }

    @Transactional(readOnly = true)
    public String exportOrderCsv(LocalDate fromDate, LocalDate toDate, Long machineId) {
        LocalDateTime from = (fromDate != null) ? fromDate.atStartOfDay() : LocalDate.now().minusDays(30).atStartOfDay();
        LocalDateTime to = (toDate != null) ? toDate.atTime(LocalTime.MAX) : LocalDateTime.now();

        List<Order> orders = machineId != null
                ? orderRepository.findByMachineIdAndCreatedAtBetweenOrderByCreatedAtDesc(machineId, from, to)
                : orderRepository.findByCreatedAtBetweenOrderByCreatedAtDesc(from, to);

        StringWriter writer = new StringWriter();
        // Ghi UTF-8 BOM để Excel không lỗi font tiếng Việt
        writer.write("\uFEFF");

        // Header CSV
        writer.write("Mã Đơn Hàng,Mã Máy,Tổng Tiền (VND),Phương Thức,Thanh Toán,Nhả Hàng,Ngày Tạo\r\n");

        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

        for (Order order : orders) {
            writer.write(String.format("%s,%s,%s,%s,%s,%s,%s\r\n",
                    escapeCsv(order.getOrderCode()),
                    escapeCsv(order.getMachineId() != null ? String.valueOf(order.getMachineId()) : ""),
                    escapeCsv(order.getTotalAmount() != null ? order.getTotalAmount().toPlainString() : "0"),
                    escapeCsv(order.getPaymentMethod() != null ? order.getPaymentMethod().name() : ""),
                    escapeCsv(order.getPaymentStatus() != null ? order.getPaymentStatus().name() : ""),
                    escapeCsv(order.getDispenseStatus() != null ? order.getDispenseStatus().name() : ""),
                    escapeCsv(order.getCreatedAt() != null ? order.getCreatedAt().format(formatter) : "")
            ));
        }

        return writer.toString();
    }

    @Transactional(readOnly = true)
    public byte[] exportOrderPdf(LocalDate fromDate, LocalDate toDate, Long machineId) {
        LocalDateTime from = (fromDate != null) ? fromDate.atStartOfDay() : LocalDate.now().minusDays(30).atStartOfDay();
        LocalDateTime to = (toDate != null) ? toDate.atTime(LocalTime.MAX) : LocalDateTime.now();

        List<Order> orders = machineId != null
                ? orderRepository.findByMachineIdAndCreatedAtBetweenOrderByCreatedAtDesc(machineId, from, to)
                : orderRepository.findByCreatedAtBetweenOrderByCreatedAtDesc(from, to);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4.rotate(), 24, 24, 28, 28);
        PdfWriter.getInstance(document, out);
        document.open();

        Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16, new Color(16, 185, 129));
        Font subFont = FontFactory.getFont(FontFactory.HELVETICA, 10, Color.DARK_GRAY);
        Font headerFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, Color.WHITE);
        Font cellFont = FontFactory.getFont(FontFactory.HELVETICA, 9, Color.BLACK);

        Paragraph title = new Paragraph("FRESHVEND - BAO CAO DOANH THU & DON HANG", titleFont);
        title.setAlignment(Element.ALIGN_CENTER);
        document.add(title);

        DateTimeFormatter dateFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd");
        Paragraph period = new Paragraph(
                String.format("Ky bao cao: %s den %s | Tong so don: %d",
                        from.toLocalDate().format(dateFmt),
                        to.toLocalDate().format(dateFmt),
                        orders.size()),
                subFont);
        period.setAlignment(Element.ALIGN_CENTER);
        period.setSpacingAfter(14f);
        document.add(period);

        PdfPTable table = new PdfPTable(new float[]{2.2f, 1.0f, 1.6f, 1.4f, 1.6f, 1.6f, 2.2f});
        table.setWidthPercentage(100);

        String[] headers = {"Ma Don Hang", "May", "Tong Tien (VND)", "Phuong Thuc", "Thanh Toan", "Nha Hang", "Ngay Tao"};
        for (String h : headers) {
            PdfPCell cell = new PdfPCell(new Phrase(h, headerFont));
            cell.setBackgroundColor(new Color(15, 23, 42));
            cell.setPadding(6f);
            table.addCell(cell);
        }

        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        BigDecimal totalPaid = BigDecimal.ZERO;
        for (Order order : orders) {
            if (order.getPaymentStatus() == com.example.app.entity.PaymentStatus.SUCCESS
                    && order.getDispenseStatus() != com.example.app.entity.DispenseStatus.JAMMED
                    && order.getDispenseStatus() != com.example.app.entity.DispenseStatus.REFUNDED
                    && order.getTotalAmount() != null) {
                totalPaid = totalPaid.add(order.getTotalAmount());
            }
            table.addCell(new PdfPCell(new Phrase(toAscii(order.getOrderCode()), cellFont)));
            table.addCell(new PdfPCell(new Phrase(order.getMachineId() != null ? String.valueOf(order.getMachineId()) : "", cellFont)));
            table.addCell(new PdfPCell(new Phrase(order.getTotalAmount() != null ? order.getTotalAmount().toPlainString() : "0", cellFont)));
            table.addCell(new PdfPCell(new Phrase(order.getPaymentMethod() != null ? order.getPaymentMethod().name() : "", cellFont)));
            table.addCell(new PdfPCell(new Phrase(order.getPaymentStatus() != null ? order.getPaymentStatus().name() : "", cellFont)));
            table.addCell(new PdfPCell(new Phrase(order.getDispenseStatus() != null ? order.getDispenseStatus().name() : "", cellFont)));
            table.addCell(new PdfPCell(new Phrase(order.getCreatedAt() != null ? order.getCreatedAt().format(formatter) : "", cellFont)));
        }

        document.add(table);

        Paragraph summary = new Paragraph(
                "Tong doanh thu hop le (SUCCESS & khong JAMMED): " + totalPaid.toPlainString() + " VND",
                FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11, Color.BLACK));
        summary.setSpacingBefore(12f);
        document.add(summary);

        document.close();
        return out.toByteArray();
    }

    private String toAscii(String input) {
        if (input == null) return "";
        String normalized = Normalizer.normalize(input, Normalizer.Form.NFD);
        return normalized.replaceAll("\\p{M}", "").replace('đ', 'd').replace('Đ', 'D');
    }

    private double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private String escapeCsv(String data) {
        if (data == null) return "";
        if (data.contains(",") || data.contains("\"") || data.contains("\n") || data.contains("\r")) {
            data = data.replace("\"", "\"\"");
            return "\"" + data + "\"";
        }
        return data;
    }

    private static class ProductAccumulator {
        long spoiledQty = 0;
        long importedQty = 0;
        BigDecimal totalLoss = BigDecimal.ZERO;
    }
}
