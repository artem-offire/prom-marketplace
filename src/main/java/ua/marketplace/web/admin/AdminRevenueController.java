package ua.marketplace.web.admin;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import ua.marketplace.billing.RevenueReportService;
import ua.marketplace.billing.dto.RevenueReportDto;

/** Звіт доходів за джерелами з діаграмою на CSS (без JavaScript). */
@Controller
public class AdminRevenueController {

    private final RevenueReportService reportService;

    public AdminRevenueController(RevenueReportService reportService) {
        this.reportService = reportService;
    }

    /** Рядок діаграми: share це ширина стовпчика у відсотках від найбільшого джерела. */
    public record Bar(String account, BigDecimal amount, int share) {
    }

    @GetMapping("/admin/revenue")
    public String revenue(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                          Model model) {
        RevenueReportDto report = reportService.revenue(from, to);
        BigDecimal max = report.lines().stream().map(RevenueReportDto.Line::amount)
            .reduce(BigDecimal.ZERO, BigDecimal::max);
        List<Bar> bars = report.lines().stream().map(l -> new Bar(l.account(), l.amount(), share(l.amount(), max)))
            .toList();
        model.addAttribute("report", report);
        model.addAttribute("bars", bars);
        return "admin/revenue";
    }

    private static int share(BigDecimal value, BigDecimal max) {
        if (max.signum() <= 0 || value.signum() <= 0) {
            return 0;
        }
        return value.multiply(BigDecimal.valueOf(100)).divide(max, 0, RoundingMode.HALF_UP).intValue();
    }
}
