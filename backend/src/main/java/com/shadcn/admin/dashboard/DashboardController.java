package com.shadcn.admin.dashboard;

import com.shadcn.admin.common.CsvDownload;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import static org.springframework.format.annotation.DateTimeFormat.ISO.DATE;

@RestController
@RequestMapping("/api/v1/dashboard")
class DashboardController {
    private final DashboardService dashboard;

    DashboardController(DashboardService dashboard) {
        this.dashboard = dashboard;
    }

    @GetMapping("/overview")
    DashboardService.Overview overview(@RequestParam(required = false) @DateTimeFormat(iso = DATE) LocalDate from,
                                       @RequestParam(required = false) @DateTimeFormat(iso = DATE) LocalDate to) {
        return dashboard.overview(dashboard.range(from, to, true));
    }

    @GetMapping("/analytics")
    DashboardService.Analytics analytics(@RequestParam(required = false) @DateTimeFormat(iso = DATE) LocalDate from,
                                         @RequestParam(required = false) @DateTimeFormat(iso = DATE) LocalDate to) {
        return dashboard.analytics(dashboard.range(from, to, false));
    }

    @GetMapping("/report")
    ResponseEntity<byte[]> report(@RequestParam(required = false) @DateTimeFormat(iso = DATE) LocalDate from,
                                  @RequestParam(required = false) @DateTimeFormat(iso = DATE) LocalDate to) {
        var range = dashboard.range(from, to, true);
        var overview = dashboard.overview(range);
        var analytics = dashboard.analytics(range);
        return CsvDownload.response("dashboard-report.csv", new String[] {"metric", "period", "value"}, csv -> {
            csv.printRecord("data source", "", overview.demo() ? "demo" : "production");
            csv.printRecord("UTC start inclusive", "", range.from());
            csv.printRecord("UTC end exclusive", "", range.to());
            csv.printRecord("revenue (USD)", "", overview.revenue());
            csv.printRecord("subscriptions", "", overview.subscriptions());
            csv.printRecord("sales", "", overview.sales());
            csv.printRecord("active now", "", overview.activeNow());
            csv.printRecord("clicks", "", analytics.clicks());
            csv.printRecord("daily unique visitor counts", "", analytics.uniqueVisitors());
            csv.printRecord("bounce rate (%)", "", analytics.bounceRate());
            csv.printRecord("average session (seconds)", "", analytics.averageSessionSeconds());
            for (var point : overview.monthlyRevenue()) {
                csv.printRecord("monthly revenue (USD)", point.name(), point.total());
            }
        });
    }
}
