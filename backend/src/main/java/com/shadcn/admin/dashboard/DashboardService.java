package com.shadcn.admin.dashboard;

import com.shadcn.admin.common.ApiProblem;
import com.shadcn.admin.common.SqlTime;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class DashboardService {
    private final JdbcClient jdbc;
    private final Clock clock;
    private final boolean demo;

    DashboardService(JdbcClient jdbc, Clock clock, Environment environment) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.demo = environment.matchesProfiles("demo");
    }

    Range range(LocalDate from, LocalDate to, boolean overview) {
        LocalDate today = LocalDate.now(clock);
        LocalDate end = to == null ? today.plusDays(1) : to;
        LocalDate start = from == null
                ? (overview ? end.minusDays(1).withDayOfMonth(1).minusMonths(11) : end.minusDays(42))
                : from;
        long days = ChronoUnit.DAYS.between(start, end);
        if (days < 1 || days > 366 || end.isAfter(today.plusDays(1)) || start.getYear() < 1900) {
            throw ApiProblem.invalid("from", "Use a date range of 1 to 366 days ending by tomorrow (UTC).");
        }
        return new Range(start, end);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Overview overview(Range range) {
        var totals = data("""
                SELECT coalesce(sum(amount), 0) AS revenue, count(*) AS sales
                FROM sales_transactions
                WHERE demo = :demo AND sold_at >= :from AND sold_at < :to
                """, range).query(Totals.class).single();
        long subscriptions = data("""
                SELECT count(*) FROM subscriptions WHERE demo = :demo
                AND started_at < :to AND (ended_at IS NULL OR ended_at >= :to)
                """, range).query(Long.class).single();
        var instant = clock.instant();
        long activeNow = jdbc.sql("""
                SELECT count(DISTINCT s.principal_name)
                FROM spring_session s JOIN users u ON u.id::text = s.principal_name
                WHERE s.expiry_time > :now AND s.last_access_time >= :recent
                  AND u.status = 'active' AND u.deleted_at IS NULL AND u.password_hash IS NOT NULL
                  AND NOT u.demo AND (NOT u.verification_required OR u.verified_at IS NOT NULL)
                """).param("now", instant.toEpochMilli()).param("recent", instant.minusSeconds(300).toEpochMilli())
                .query(Long.class).single();
        var monthly = data("""
                WITH months AS (
                    SELECT generate_series(date_trunc('month', CAST(:from AS date)),
                        date_trunc('month', CAST(:to AS date) - 1), interval '1 month') AS month
                ), totals AS (
                    SELECT date_trunc('month', sold_at) AS month, sum(amount) AS total
                    FROM sales_transactions WHERE demo = :demo AND sold_at >= :from AND sold_at < :to GROUP BY 1
                )
                SELECT to_char(months.month, 'YYYY-MM') AS name, coalesce(totals.total, 0) AS total
                FROM months LEFT JOIN totals USING (month) ORDER BY months.month
                """, range).query(RevenuePoint.class).list();
        var recent = data("""
                SELECT id, customer_name, customer_email, amount, sold_at
                FROM sales_transactions WHERE demo = :demo AND sold_at >= :from AND sold_at < :to
                ORDER BY sold_at DESC, id LIMIT 5
                """, range).query((row, n) -> new Sale(row.getObject("id", UUID.class), row.getString("customer_name"),
                        row.getString("customer_email"), row.getBigDecimal("amount"), SqlTime.read(row, "sold_at"))).list();
        return new Overview(demo, range.from(), range.to(), totals.revenue(), subscriptions, totals.sales(), activeNow,
                monthly, recent);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Analytics analytics(Range range) {
        var totals = data("""
                SELECT coalesce(sum(clicks), 0) AS clicks, coalesce(sum(visitors), 0) AS visitors,
                    sum(bounces) * 100.0 / nullif(sum(sessions), 0) AS bounce_rate,
                    sum(duration_seconds) * 1.0 / nullif(sum(sessions), 0) AS average_session_seconds
                FROM analytics_daily WHERE demo = :demo AND day >= :from AND day < :to
                """, range).query(AnalyticsTotals.class).single();
        var points = data("""
                SELECT to_char(date_trunc('week', day), 'YYYY-MM-DD') AS name,
                    sum(clicks) AS clicks, sum(visitors) AS visitors
                FROM analytics_daily WHERE demo = :demo AND day >= :from AND day < :to
                GROUP BY 1 ORDER BY 1
                """, range).query(TrafficPoint.class).list();
        var referrers = data("""
                SELECT referrer AS name, sum(sessions) AS value
                FROM analytics_daily WHERE demo = :demo AND day >= :from AND day < :to
                GROUP BY referrer ORDER BY value DESC, referrer LIMIT 10
                """, range).query(Breakdown.class).list();
        var devices = data("""
                SELECT device AS name, sum(sessions) AS value
                FROM analytics_daily WHERE demo = :demo AND day >= :from AND day < :to
                GROUP BY device ORDER BY value DESC, device LIMIT 10
                """, range).query(Breakdown.class).list();
        return new Analytics(demo, range.from(), range.to(), totals.clicks(), totals.visitors(), totals.bounceRate(),
                totals.averageSessionSeconds(), points, referrers, devices);
    }

    private JdbcClient.StatementSpec data(String sql, Range range) {
        var query = jdbc.sql(sql).param("demo", demo).param("to", range.to());
        if (sql.contains(":from")) {
            query.param("from", range.from());
        }
        return query;
    }

    record Range(LocalDate from, LocalDate to) {}
    record Totals(BigDecimal revenue, long sales) {}
    record RevenuePoint(String name, BigDecimal total) {}
    record Sale(UUID id, String customerName, String customerEmail, BigDecimal amount, Instant soldAt) {}
    record Overview(boolean demo, LocalDate from, LocalDate to, BigDecimal revenue, long subscriptions,
                    long sales, long activeNow, List<RevenuePoint> monthlyRevenue, List<Sale> recentSales) {}
    record AnalyticsTotals(long clicks, long visitors, BigDecimal bounceRate, BigDecimal averageSessionSeconds) {}
    record TrafficPoint(String name, long clicks, long visitors) {}
    record Breakdown(String name, long value) {}
    record Analytics(boolean demo, LocalDate from, LocalDate to, long clicks, long uniqueVisitors,
                     BigDecimal bounceRate, BigDecimal averageSessionSeconds, List<TrafficPoint> traffic,
                     List<Breakdown> referrers, List<Breakdown> devices) {}
}
