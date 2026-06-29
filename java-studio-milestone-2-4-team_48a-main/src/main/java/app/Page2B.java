package app;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.javalin.http.Context;
import io.javalin.http.Handler;

// Level 2B people and injuries page: filters, stats, pie chart, bar chart, and table //
public class Page2B implements Handler {

    public static final String URL = "/people";

    private static List<String> cachedYears;

    private static final String[] AGE_BUCKETS = { "18-25", "26-35", "36-45", "46-55", "56-65", "66+" };
    private static final String[] AGE_BUCKET_SQL = {
        "p.AGE_GROUP IN ('18-21','22-25')",
        "p.AGE_GROUP IN ('26-29','30-39')",
        "p.AGE_GROUP = '40-49'",
        "p.AGE_GROUP = '50-59'",
        "p.AGE_GROUP IN ('60-64','65-69')",
        "p.AGE_GROUP = '70+'"
    };
    private static final int GRADIENT_DARK_RGB = 0x291380;
    private static final int GRADIENT_LIGHT_RGB = 0xD4CCEF;

    // Returns a purple gradient hex colour for chart segment index //
    private static String gradientColor(int index, int count) {
        if (count <= 1) {
            return "#291380";
        }
        double t = (double) index / (count - 1);
        int r1 = (GRADIENT_DARK_RGB >> 16) & 0xFF;
        int g1 = (GRADIENT_DARK_RGB >> 8) & 0xFF;
        int b1 = GRADIENT_DARK_RGB & 0xFF;
        int r2 = (GRADIENT_LIGHT_RGB >> 16) & 0xFF;
        int g2 = (GRADIENT_LIGHT_RGB >> 8) & 0xFF;
        int b2 = GRADIENT_LIGHT_RGB & 0xFF;
        int r = (int) Math.round(r1 + (r2 - r1) * t);
        int g = (int) Math.round(g1 + (g2 - g1) * t);
        int b = (int) Math.round(b1 + (b2 - b1) * t);
        return String.format("#%02x%02x%02x", r, g, b);
    }

    // Main handler: reads filters, loads data, and renders the people dashboard //
    @Override
    public void handle(Context context) throws Exception {
        String groupBy = sanitiseParam(context.queryParam("groupBy"), "road_user",
                new String[] { "road_user", "gender", "injury", "age" });
        String hospital = sanitiseParam(context.queryParam("hospital"), "all",
                new String[] { "all", "yes", "no" });
        String ejected = sanitiseParam(context.queryParam("ejected"), "all",
                new String[] { "all", "yes", "no" });

        List<String> availableYears = new ArrayList<>();
        PeoplePageData data;
        try {
            data = loadData(groupBy, hospital, ejected, context.queryParam("year"), availableYears);
        } catch (Exception e) {
            data = null;
            if (availableYears.isEmpty()) {
                try (Connection connection = DriverManager.getConnection(JDBCConnection.DATABASE);
                        Statement statement = connection.createStatement()) {
                    availableYears.addAll(availableYears(statement));
                } catch (Exception ignored) {
                    // year dropdown falls back to All Years only
                }
            }
        }
        String year = data != null ? data.year : sanitiseYear(context.queryParam("year"), availableYears);

        String html = PageLayout.pageStart("People & Injuries", "people");
        html += PageLayout.pageTitle(
                "People & Injuries",
                "Focused view of people involved in accidents, injury outcomes, and demographics. "
                        + "Use the filters to explore how people and injuries vary across different categories.");

        html += "<main>";

        html += """
            <form id='people-filter-form' class='filter-bar' method='get' action='/people'>
                <h3>Analysis Options</h3>
                <div class='filter-grid' style='grid-template-columns: repeat(4, 1fr);'>
                    <div class='filter-group'>
                        <label for='groupBy'>Group By</label>
                        <select id='groupBy' name='groupBy' onchange='this.form.submit()'>
            """
                + option("road_user", groupBy, "Road User Type")
                + option("gender", groupBy, "Gender")
                + option("injury", groupBy, "Injury Level")
                + option("age", groupBy, "Age Group")
                + """
                        </select>
                    </div>
                    <div class='filter-group'>
                        <label for='hospital'>Hospital Admissions</label>
                        <select id='hospital' name='hospital' onchange='this.form.submit()'>
            """
                + option("all", hospital, "All Cases")
                + option("yes", hospital, "Hospitalized Only")
                + option("no", hospital, "Not Hospitalized")
                + """
                        </select>
                    </div>
                    <div class='filter-group'>
                        <label for='ejected'>Ejection Status</label>
                        <select id='ejected' name='ejected' onchange='this.form.submit()'>
            """
                + option("all", ejected, "All Cases")
                + option("yes", ejected, "Ejected")
                + option("no", ejected, "Not Ejected")
                + """
                        </select>
                    </div>
                    <div class='filter-group'>
                        <label for='year'>Year</label>
                        <select id='year' name='year' onchange='this.form.submit()'>
            """
                + buildYearOptions(year, availableYears)
                + """
                        </select>
                    </div>
                </div>
            </form>
            """;

        html += "<div id='people-dashboard' class='people-dashboard'>";
        if (data == null) {
            html += "<div class='card'><p class='db-placeholder'>Database error. Could not load data.</p></div>";
        } else {
            html += renderDashboard(data);
        }
        html += "</div>";

        html += PEOPLE_FILTER_SCRIPT;
        html += "</main>";
        html += PageLayout.pageEnd();
        context.html(html);
    }

    // Assembles stats cards, charts, and detail table into the dashboard layout //
    private static String renderDashboard(PeoplePageData data) {
        StringBuilder html = new StringBuilder();
        html.append(renderStats(data));
        html.append("<div class='charts-grid'>");
        html.append("<div class='card'><h2 id='dist-title'>").append(data.distTitle).append("</h2>");
        html.append("<div id='pie-container'>").append(buildPieChart(data.pieSlices)).append("</div>");
        html.append("</div>");
        html.append("<div class='card'><h2 id='bar-title'>").append(data.barTitle).append("</h2>");
        html.append("<div id='bar-container'>").append(buildBarChart(data.barHeights)).append("</div>");
        html.append("</div></div>");
        html.append("<div class='card'><h2>Detailed Statistics</h2>");
        html.append("<div id='table-container'>").append(buildDetailTable(data.tableRows)).append("</div>");
        html.append("</div>");
        return html.toString();
    }

    // Builds the four summary stat cards at the top of the page //
    private static String renderStats(PeoplePageData data) {
        return "<div class='stats-grid' id='people-stats'>"
                + statCard("stat-total", "Total People", data.totalPeople, "integer")
                + statCard("stat-hospitalized", "Hospitalized", data.hospitalized, "integer")
                + statCard("stat-ejected", "Ejected", data.ejected, "integer")
                + statCard("stat-avg-age", "Avg. Age",
                        data.avgAge > 0 ? String.valueOf(data.avgAge) : "—",
                        data.avgAge > 0 ? "decimal" : "text")
                + "</div>";
    }

    // Queries the database and populates all dashboard data for the current filters //
    private static PeoplePageData loadData(String groupBy, String hospital, String ejected,
            String yearParam, List<String> availableYears) throws Exception {
        PeoplePageData data = new PeoplePageData();
        data.groupBy = groupBy;
        data.hospital = hospital;
        data.ejectedFilter = ejected;

        Connection connection = DriverManager.getConnection(JDBCConnection.DATABASE);
        try {
            Statement statement = connection.createStatement();
            statement.setQueryTimeout(60);
            availableYears.addAll(availableYears(statement));
            data.year = sanitiseYear(yearParam, availableYears);
            data.distTitle = distributionTitle(groupBy);
            data.barTitle = barChartTitle(groupBy);

            String personWhere = personWhere(hospital, ejected, data.year);

            querySummaryStats(statement, personWhere, data);
            data.distribution = queryDistribution(statement, groupBy, personWhere);
            data.tableRows = queryTableRows(statement, groupBy, personWhere);
            data.pieSlices = computePieSlices(data.distribution);
            data.barHeights = computeBarHeights(hospitalizationRatesFromTableRows(data.tableRows));
        } finally {
            connection.close();
        }
        return data;
    }

    // Converts hospitalization rate percentages into bar heights for the chart //
    private static List<BarHeight> computeBarHeights(Map<String, Double> rates) {
        final int plotHeight = 160;
        List<BarHeight> bars = new ArrayList<>();
        int shade = 0;
        int total = rates.size();
        for (Map.Entry<String, Double> entry : rates.entrySet()) {
            double rate = entry.getValue();
            int height = (int) Math.round((rate * plotHeight) / 100.0);
            if (rate > 0 && height < 8) {
                height = 8;
            }
            bars.add(new BarHeight(entry.getKey(), rate, height,
                    gradientColor(shade, Math.max(total, 1))));
            shade++;
        }
        return bars;
    }

    // Client-side animation script for stats, pie chart, bars, and table rows //
    private static final String PEOPLE_FILTER_SCRIPT = """
        <script>
        (function () {
          const dash = document.getElementById('people-dashboard');
          if (!dash) return;

          const ANIM_MS = 850;

          function fmt(n) {
            return Number(n).toLocaleString('en-AU');
          }

          function easeOutCubic(t) {
            return 1 - Math.pow(1 - t, 3);
          }

          function animateValue(from, to, duration, onUpdate, onDone) {
            const start = performance.now();
            function tick(now) {
              const t = Math.min(1, (now - start) / duration);
              onUpdate(from + (to - from) * easeOutCubic(t));
              if (t < 1) requestAnimationFrame(tick);
              else if (onDone) onDone();
            }
            requestAnimationFrame(tick);
          }

          function flash(el) {
            el.classList.remove('stat-updated');
            void el.offsetWidth;
            el.classList.add('stat-updated');
          }

          function animateStats() {
            document.querySelectorAll('#people-stats .s-value[data-target]').forEach(el => {
              const type = el.dataset.valueType;
              if (type === 'text') {
                el.textContent = el.dataset.target;
                return;
              }
              const target = parseFloat(el.dataset.target);
              el.textContent = type === 'decimal' ? '0.0' : '0';
              animateValue(0, target, ANIM_MS, v => {
                el.textContent = type === 'decimal' ? v.toFixed(1) : fmt(Math.round(v));
              }, () => flash(el));
            });
          }

          function pieSlicePath(cx, cy, r, startDeg, endDeg, fill) {
            const sweep = endDeg - startDeg;
            if (sweep >= 359.99) {
              return '<circle cx="' + cx + '" cy="' + cy + '" r="' + r + '" fill="' + fill + '"/>';
            }
            if (sweep <= 0.01) {
              return '<path fill="' + fill + '" d="M ' + cx + ' ' + cy + ' L ' + cx + ' ' + cy + ' Z"/>';
            }
            const start = startDeg * Math.PI / 180;
            const end = endDeg * Math.PI / 180;
            const x1 = cx + r * Math.cos(start);
            const y1 = cy + r * Math.sin(start);
            const x2 = cx + r * Math.cos(end);
            const y2 = cy + r * Math.sin(end);
            const large = sweep > 180 ? 1 : 0;
            return '<path fill="' + fill + '" d="M ' + cx + ' ' + cy
              + ' L ' + x1.toFixed(2) + ' ' + y1.toFixed(2)
              + ' A ' + r + ' ' + r + ' 0 ' + large + ' 1 '
              + x2.toFixed(2) + ' ' + y2.toFixed(2) + ' Z"/>';
          }

          function initPieHover(container) {
            const wrap = container && container.querySelector('.pie-chart-wrap');
            if (!wrap) return;
            const visual = wrap.querySelector('.pie-chart-visual');
            const tip = visual && visual.querySelector('.pie-chart-tip');
            if (!tip || !visual) return;
            const tipPct = tip.querySelector('.pie-tip-pct');
            const tipLabel = tip.querySelector('.pie-tip-label');
            const segments = wrap.querySelectorAll('.pie-segment');
            const legends = wrap.querySelectorAll('[data-legend-pie]');

            function showSlice(index) {
              const g = segments[index];
              if (!g) return;
              const count = parseInt(g.dataset.count, 10) || 0;
              tipPct.textContent = fmt(count);
              tipLabel.textContent = g.dataset.label || '';
              tip.classList.add('is-visible');
              tip.setAttribute('aria-hidden', 'false');
              segments.forEach(s => s.classList.remove('is-active'));
              legends.forEach(l => l.classList.remove('is-active'));
              g.classList.add('is-active');
              if (legends[index]) legends[index].classList.add('is-active');
            }

            function hideSlice() {
              tip.classList.remove('is-visible');
              tip.setAttribute('aria-hidden', 'true');
              segments.forEach(s => s.classList.remove('is-active'));
              legends.forEach(l => l.classList.remove('is-active'));
            }

            segments.forEach((g, i) => {
              g.onmouseenter = () => showSlice(i);
              g.onmouseleave = hideSlice;
            });
            legends.forEach((span, i) => {
              span.onmouseenter = () => showSlice(i);
              span.onmouseleave = hideSlice;
            });
          }

          function animatePieChart(container) {
            const wrap = container && container.querySelector('.pie-chart-wrap');
            if (!wrap) return;
            wrap.querySelectorAll('.pie-segment').forEach(g => {
              const start = parseFloat(g.dataset.start);
              const end = parseFloat(g.dataset.end);
              const path = g.querySelector('path, circle');
              if (!path) return;
              const fill = path.getAttribute('fill');
              animateValue(0, 1, ANIM_MS, t => {
                const currentEnd = start + (end - start) * t;
                g.innerHTML = pieSlicePath(50, 50, 45, start, currentEnd, fill);
              });
            });
            wrap.querySelectorAll('[data-legend-pie]').forEach(span => {
              const target = parseInt(span.dataset.targetCount, 10) || 0;
              const countEl = span.querySelector('.legend-count');
              animateValue(0, target, ANIM_MS, v => {
                if (countEl) countEl.textContent = '(' + fmt(Math.round(v)) + ')';
              });
            });
            initPieHover(container);
          }

          function fmtRate(v) {
            return v.toFixed(1) + '%';
          }

          function animateBars(bars) {
            bars.forEach(b => {
              const wrap = document.querySelector('[data-bar="' + CSS.escape(b.label) + '"]');
              if (!wrap) return;
              const bar = wrap.querySelector('.chart-bar');
              const value = wrap.querySelector('.chart-bar-value');
              const legend = document.querySelector('[data-legend-bar="' + CSS.escape(b.label) + '"]');
              if (bar) {
                bar.dataset.targetHeight = b.height;
                bar.dataset.targetRate = b.rate;
                bar.dataset.barColor = b.color;
                bar.style.height = '0px';
                bar.style.background = b.color;
              }
              if (value) value.textContent = '0%';
              if (legend) {
                legend.querySelector('i').style.background = b.color;
                const countEl = legend.querySelector('.legend-count');
                if (countEl) countEl.textContent = '(0%)';
              }
            });
            void document.body.offsetWidth;
            bars.forEach(b => {
              const wrap = document.querySelector('[data-bar="' + CSS.escape(b.label) + '"]');
              if (!wrap) return;
              const bar = wrap.querySelector('.chart-bar');
              const value = wrap.querySelector('.chart-bar-value');
              const legend = document.querySelector('[data-legend-bar="' + CSS.escape(b.label) + '"]');
              const countEl = legend && legend.querySelector('.legend-count');
              if (bar) bar.style.height = b.height + 'px';
              animateValue(0, b.rate, ANIM_MS, v => {
                const shown = fmtRate(v);
                if (value) value.textContent = shown;
                if (countEl) countEl.textContent = '(' + shown + ')';
              });
            });
          }

          function barsFromDom() {
            return [...document.querySelectorAll('[data-bar]')].map(wrap => {
              const bar = wrap.querySelector('.chart-bar');
              return {
                label: wrap.dataset.bar,
                height: parseInt(bar.dataset.targetHeight, 10) || 0,
                rate: parseFloat(bar.dataset.targetRate) || 0,
                color: bar.dataset.barColor || bar.style.backgroundColor
              };
            });
          }

          function animateTableRows() {
            const tbody = document.getElementById('people-table-body');
            if (!tbody) return;
            tbody.querySelectorAll('.table-row-enter').forEach((row, i) => {
              row.style.animationDelay = (i * 40) + 'ms';
              row.classList.add('table-row-visible');
            });
          }

          function playEntranceAnimations() {
            animateStats();
            animateBars(barsFromDom());
            animatePieChart(document.getElementById('pie-container'));
            requestAnimationFrame(animateTableRows);
          }

          document.addEventListener('DOMContentLoaded', playEntranceAnimations);
        })();
        </script>
        """;

    // Builds the SQL WHERE clause for hospital, ejection, and year filters //
    private static String personWhere(String hospital, String ejected, String year) {
        List<String> conditions = new ArrayList<>();
        if ("yes".equals(hospital)) {
            conditions.add("p.TAKEN_HOSPITAL = 'Y'");
        } else if ("no".equals(hospital)) {
            conditions.add("p.TAKEN_HOSPITAL = 'N'");
        }
        if ("yes".equals(ejected)) {
            conditions.add("p.EJECTED_CODE IN (1, 2, 3)");
        } else if ("no".equals(ejected)) {
            conditions.add("p.EJECTED_CODE = 0");
        }
        if (!"all".equals(year)) {
            int y = Integer.parseInt(year);
            conditions.add("p.ACCIDENT_NO IN (SELECT ACCIDENT_NO FROM Accident WHERE ACCIDENT_DATE >= '"
                    + year + "-01-01' AND ACCIDENT_DATE < '" + (y + 1) + "-01-01')");
        }
        if (conditions.isEmpty()) {
            return "";
        }
        return " WHERE " + String.join(" AND ", conditions);
    }

    // Returns cached distinct years from the Accident table, newest first //
    private static List<String> availableYears(Statement statement) throws Exception {
        if (cachedYears != null) {
            return cachedYears;
        }
        cachedYears = List.copyOf(queryYears(statement));
        return cachedYears;
    }

    // Loads distinct years from accidents //
    private static List<String> queryYears(Statement statement) throws Exception {
        List<String> years = new ArrayList<>();
        ResultSet rs = statement.executeQuery("""
                SELECT DISTINCT strftime('%Y', ACCIDENT_DATE) AS yr
                FROM Accident
                WHERE ACCIDENT_DATE IS NOT NULL
                ORDER BY yr DESC
                """);
        while (rs.next()) {
            String yr = rs.getString("yr");
            if (yr != null && !yr.isBlank()) {
                years.add(yr);
            }
        }
        return years;
    }

    // Loads total, hospitalized, ejected, and average age in one query //
    private static void querySummaryStats(Statement statement, String personWhere,
            PeoplePageData data) throws Exception {
        String sql = "SELECT COUNT(*) AS total, "
                + "SUM(CASE WHEN p.TAKEN_HOSPITAL = 'Y' THEN 1 ELSE 0 END) AS hospitalized, "
                + "SUM(CASE WHEN p.EJECTED_CODE IN (1, 2, 3) THEN 1 ELSE 0 END) AS ejected, "
                + "ROUND(AVG(" + ageMidpointExpr() + "), 1) AS avg_age "
                + "FROM Person p " + personWhere;
        ResultSet rs = statement.executeQuery(sql);
        if (rs.next()) {
            data.totalPeople = rs.getLong("total");
            data.hospitalized = rs.getLong("hospitalized");
            data.ejected = rs.getLong("ejected");
            data.avgAge = rs.getObject("avg_age") == null ? 0 : rs.getDouble("avg_age");
        }
    }

    // Derives hospitalization rates for the bar chart from table row aggregates //
    private static Map<String, Double> hospitalizationRatesFromTableRows(List<TableRow> rows) {
        Map<String, Double> rates = new LinkedHashMap<>();
        for (TableRow row : rows) {
            if (row.count > 0) {
                double rate = row.hospitalized * 100.0 / row.count;
                rates.put(row.category, Math.round(rate * 10.0) / 10.0);
            }
        }
        return rates;
    }

    // SQL expression mapping AGE_GROUP codes to numeric midpoints for averaging //
    private static String ageMidpointExpr() {
        return """
            CASE p.AGE_GROUP
                WHEN '0-4' THEN 2
                WHEN '5-Dec' THEN 8.5
                WHEN '13-15' THEN 14
                WHEN '16-17' THEN 16.5
                WHEN '18-21' THEN 19.5
                WHEN '22-25' THEN 23.5
                WHEN '26-29' THEN 27.5
                WHEN '30-39' THEN 34.5
                WHEN '40-49' THEN 44.5
                WHEN '50-59' THEN 54.5
                WHEN '60-64' THEN 62
                WHEN '65-69' THEN 67
                WHEN '70+' THEN 75
                ELSE NULL
            END""";
    }

    // Queries person counts grouped by the selected category for the pie chart //
    private static Map<String, Long> queryDistribution(Statement statement, String groupBy,
            String personWhere) throws Exception {
        Map<String, Long> rows = new LinkedHashMap<>();
        String sql = switch (groupBy) {
            case "gender" -> """
                SELECT CASE p.SEX
                    WHEN 'M' THEN 'Male'
                    WHEN 'F' THEN 'Female'
                    WHEN 'U' THEN 'Unknown'
                    ELSE 'Not Stated'
                END AS category, COUNT(*) AS cnt
                """
                    + "FROM Person p " + personWhere + """
                 GROUP BY category
                 ORDER BY cnt DESC
                """;
            case "injury" -> """
                SELECT COALESCE(i.INJ_LEVEL_DESC, 'Not Stated') AS category, COUNT(*) AS cnt
                FROM Person p
                LEFT JOIN Injury i ON p.INJ_LEVEL = i.INJ_LEVEL """
                    + personWhere + """
                 GROUP BY category
                 ORDER BY cnt DESC
                """;
            case "age" -> "SELECT " + groupExpression("age") + " AS category, COUNT(*) AS cnt "
                    + "FROM Person p " + personWhere + " GROUP BY category ORDER BY "
                    + ageOrderByClause();
            default -> """
                SELECT CASE ru.ROAD_USER_TYPE_DESC
                    WHEN 'Drivers' THEN 'Driver'
                    WHEN 'Passengers' THEN 'Passenger'
                    WHEN 'Pedestrians' THEN 'Pedestrian'
                    WHEN 'Bicyclists' THEN 'Cyclist'
                    WHEN 'Motorcyclists' THEN 'Motorcyclist'
                    ELSE COALESCE(ru.ROAD_USER_TYPE_DESC, 'Not Stated')
                END AS category, COUNT(*) AS cnt
                FROM Person p
                LEFT JOIN Road_User ru ON p.ROAD_USER_TYPE = ru.ROAD_USER_TYPE """
                    + personWhere + """
                 GROUP BY category
                 ORDER BY cnt DESC
                """;
        };

        ResultSet rs = statement.executeQuery(sql);
        while (rs.next()) {
            rows.put(rs.getString("category"), rs.getLong("cnt"));
        }
        return rows;
    }

    // Queries count, hospitalized, and ejected totals per category for the detail table //
    private static List<TableRow> queryTableRows(Statement statement, String groupBy,
            String personWhere) throws Exception {
        List<TableRow> rows = new ArrayList<>();
        String orderBy = "age".equals(groupBy) ? ageOrderByClause() : "cnt DESC";
        String sql = "SELECT " + groupExpression(groupBy) + " AS category, "
                + "COUNT(*) AS cnt, "
                + "SUM(CASE WHEN p.TAKEN_HOSPITAL = 'Y' THEN 1 ELSE 0 END) AS hospitalized, "
                + "SUM(CASE WHEN p.EJECTED_CODE IN (1, 2, 3) THEN 1 ELSE 0 END) AS ejected "
                + "FROM Person p "
                + groupJoin(groupBy)
                + personWhere
                + " GROUP BY category ORDER BY " + orderBy;

        ResultSet rs = statement.executeQuery(sql);
        while (rs.next()) {
            TableRow row = new TableRow();
            row.category = rs.getString("category");
            row.count = rs.getLong("cnt");
            row.hospitalized = rs.getLong("hospitalized");
            row.ejected = rs.getLong("ejected");
            rows.add(row);
        }
        return rows;
    }

    // Builds the HTML table of detailed statistics by category //
    private static String buildDetailTable(List<TableRow> rows) {
        if (rows.isEmpty()) {
            return "<p class='db-placeholder'>No data available for the selected filters.</p>";
        }
        StringBuilder table = new StringBuilder();
        table.append("""
            <div class='table-wrap'>
                <table>
                    <thead>
                        <tr>
                            <th>Category</th>
                            <th>Count</th>
                            <th>Hospitalized</th>
                            <th>Ejected</th>
                        </tr>
                    </thead>
                    <tbody id='people-table-body'>
            """);
        for (TableRow row : rows) {
            table.append("<tr class='table-row-enter'>");
            table.append("<td>").append(escapeHtml(row.category)).append("</td>");
            table.append("<td>").append(formatCount(row.count)).append("</td>");
            table.append("<td>").append(formatCount(row.hospitalized)).append("</td>");
            table.append("<td>").append(formatCount(row.ejected)).append("</td>");
            table.append("</tr>");
        }
        table.append("</tbody></table></div>");
        return table.toString();
    }

    // SQL ORDER BY clause that sorts age group labels in logical order //
    private static String ageOrderByClause() {
        return "CASE category "
                + "WHEN '18-25' THEN 1 WHEN '26-35' THEN 2 WHEN '36-45' THEN 3 "
                + "WHEN '46-55' THEN 4 WHEN '56-65' THEN 5 WHEN '66+' THEN 6 ELSE 7 END";
    }

    // SQL CASE expression for the active group-by dimension //
    private static String groupExpression(String groupBy) {
        return switch (groupBy) {
            case "gender" -> """
                CASE p.SEX
                    WHEN 'M' THEN 'Male'
                    WHEN 'F' THEN 'Female'
                    WHEN 'U' THEN 'Unknown'
                    ELSE 'Not Stated'
                END""";
            case "injury" -> "COALESCE(i.INJ_LEVEL_DESC, 'Not Stated')";
            case "age" -> "CASE WHEN " + AGE_BUCKET_SQL[0] + " THEN '18-25'"
                    + " WHEN " + AGE_BUCKET_SQL[1] + " THEN '26-35'"
                    + " WHEN " + AGE_BUCKET_SQL[2] + " THEN '36-45'"
                    + " WHEN " + AGE_BUCKET_SQL[3] + " THEN '46-55'"
                    + " WHEN " + AGE_BUCKET_SQL[4] + " THEN '56-65'"
                    + " WHEN " + AGE_BUCKET_SQL[5] + " THEN '66+'"
                    + " ELSE 'Other' END";
            default -> """
                CASE ru.ROAD_USER_TYPE_DESC
                    WHEN 'Drivers' THEN 'Driver'
                    WHEN 'Passengers' THEN 'Passenger'
                    WHEN 'Pedestrians' THEN 'Pedestrian'
                    WHEN 'Bicyclists' THEN 'Cyclist'
                    WHEN 'Motorcyclists' THEN 'Motorcyclist'
                    ELSE COALESCE(ru.ROAD_USER_TYPE_DESC, 'Not Stated')
                END""";
        };
    }

    // Returns the JOIN clause needed for the active group-by dimension //
    private static String groupJoin(String groupBy) {
        return switch (groupBy) {
            case "injury" -> "LEFT JOIN Injury i ON p.INJ_LEVEL = i.INJ_LEVEL ";
            case "road_user" -> "LEFT JOIN Road_User ru ON p.ROAD_USER_TYPE = ru.ROAD_USER_TYPE ";
            default -> "";
        };
    }

    // Returns the pie chart title for the active group-by dimension //
    private static String distributionTitle(String groupBy) {
        return switch (groupBy) {
            case "gender" -> "Gender Distribution";
            case "injury" -> "Injury Level Distribution";
            case "age" -> "Age Group Distribution";
            default -> "Road User Type Distribution";
        };
    }

    // Returns the bar chart title for the active group-by dimension //
    private static String barChartTitle(String groupBy) {
        String groupLabel = switch (groupBy) {
            case "gender" -> "Gender";
            case "injury" -> "Injury Level";
            case "age" -> "Age Group";
            default -> "Road User Type";
        };
        return "Hospitalization Rate by " + groupLabel;
    }

    // Converts distribution counts into pie slice angles and colours //
    private static List<PieSlice> computePieSlices(Map<String, Long> segments) {
        List<PieSlice> slices = new ArrayList<>();
        if (segments.isEmpty()) {
            return slices;
        }

        List<String> labels = new ArrayList<>();
        List<Long> values = new ArrayList<>();
        long total = 0;
        int shown = 0;
        final int maxSlices = 6;

        for (Map.Entry<String, Long> entry : segments.entrySet()) {
            if (entry.getValue() <= 0) {
                continue;
            }
            total += entry.getValue();
            if (shown < maxSlices) {
                labels.add(entry.getKey());
                values.add(entry.getValue());
                shown++;
            } else {
                int last = values.size() - 1;
                if (last >= 0 && "Other".equals(labels.get(last))) {
                    values.set(last, values.get(last) + entry.getValue());
                } else {
                    labels.add("Other");
                    values.add(entry.getValue());
                }
            }
        }

        if (total == 0) {
            return slices;
        }

        double start = -90;
        for (int i = 0; i < values.size(); i++) {
            double sweep = (values.get(i) * 100.0 / total) * 3.6;
            String color = gradientColor(i, values.size());
            slices.add(new PieSlice(labels.get(i), values.get(i), start, start + sweep, color));
            start += sweep;
        }
        return slices;
    }

    // Builds the SVG pie chart and legend HTML //
    private static String buildPieChart(List<PieSlice> slices) {
        if (slices.isEmpty()) {
            return "<p class='db-placeholder'>No chart data available.</p>";
        }

        StringBuilder svg = new StringBuilder();
        svg.append("<div class='pie-chart-wrap is-ready'><div class='pie-chart-visual'>");
        svg.append("<svg class='pie-chart' viewBox='0 0 100 100' role='img' aria-label='Distribution chart'>");

        StringBuilder legend = new StringBuilder("<div class='pie-legend'>");
        for (int i = 0; i < slices.size(); i++) {
            PieSlice s = slices.get(i);
            svg.append("<g class='pie-segment chart-hoverable' data-start='")
                    .append(s.startDeg).append("' data-end='").append(s.endDeg)
                    .append("' data-count='").append(s.count).append("' data-label=\"")
                    .append(escapeHtml(s.label)).append("\">");
            svg.append(pieSlice(50, 50, 45, s.startDeg, s.startDeg, s.color));
            svg.append("</g>");

            legend.append("<span class='chart-hoverable' data-legend-pie='").append(i)
                    .append("' data-target-count='").append(s.count).append("'>");
            legend.append("<i style='background:").append(s.color).append("'></i>");
            legend.append("<span class='legend-label'>").append(escapeHtml(s.label)).append("</span>");
            legend.append("<span class='legend-count'>(0)</span>");
            legend.append("</span>");
        }
        svg.append("</svg>");
        svg.append("""
            <div class='pie-chart-tip' aria-hidden='true'>
                <span class='pie-tip-pct'></span>
                <span class='pie-tip-label'></span>
            </div>
            """);
        svg.append("</div>");
        legend.append("</div>");
        svg.append(legend);
        svg.append("</div>");
        return svg.toString();
    }

    // Builds one SVG path or circle for a pie slice segment //
    private static String pieSlice(double cx, double cy, double r, double startDeg, double endDeg,
            String fill) {
        if (endDeg - startDeg >= 359.99) {
            return "<circle cx='" + cx + "' cy='" + cy + "' r='" + r
                    + "' fill='" + fill + "'/>";
        }
        double start = Math.toRadians(startDeg);
        double end = Math.toRadians(endDeg);
        double x1 = cx + r * Math.cos(start);
        double y1 = cy + r * Math.sin(start);
        double x2 = cx + r * Math.cos(end);
        double y2 = cy + r * Math.sin(end);
        int large = (endDeg - startDeg) > 180 ? 1 : 0;
        return "<path d='M " + cx + " " + cy + " L " + fmt(x1) + " " + fmt(y1)
                + " A " + r + " " + r + " 0 " + large + " 1 " + fmt(x2) + " " + fmt(y2)
                + " Z' fill='" + fill + "'/>";
    }

    // Builds the hospitalization rate bar chart and legend HTML //
    private static String buildBarChart(List<BarHeight> bars) {
        if (bars.isEmpty()) {
            return "<p class='db-placeholder'>No chart data available.</p>";
        }
        StringBuilder html = new StringBuilder();
        html.append("<div class='bar-chart-block'>");
        html.append("<div class='chart-area'><div class='chart-bars'>");
        StringBuilder legend = new StringBuilder("<div class='pie-legend'>");
        for (BarHeight b : bars) {
            html.append("<div class='chart-bar-wrap' data-bar=\"")
                    .append(escapeHtml(b.label)).append("\">");
            html.append("<div class='chart-bar-slot'>");
            html.append("<div class='chart-bar chart-hoverable' data-target-height='")
                    .append(b.height).append("' data-target-rate='").append(b.rate)
                    .append("' data-bar-color='").append(b.color)
                    .append("' style='height:0;background:").append(b.color).append(";'>");
            html.append("<span class='chart-bar-value'>0%</span>");
            html.append("</div></div>");
            html.append("<span class='chart-bar-label'>").append(escapeHtml(b.label)).append("</span>");
            html.append("</div>");

            legend.append("<span class='chart-hoverable' data-legend-bar=\"")
                    .append(escapeHtml(b.label)).append("\">");
            legend.append("<i style='background:").append(b.color).append("'></i>");
            legend.append("<span class='legend-label'>").append(escapeHtml(b.label)).append("</span>");
            legend.append("<span class='legend-count'>(0%)</span>");
            legend.append("</span>");
        }
        html.append("</div></div>");
        legend.append("</div>");
        html.append(legend);
        html.append("</div>");
        return html.toString();
    }

    // Builds one animated stat card with a numeric target value //
    private static String statCard(String valueId, String label, long target, String type) {
        return statCard(valueId, label, String.valueOf(target), type);
    }

    // Builds one stat card with a string or numeric target value //
    private static String statCard(String valueId, String label, String target, String type) {
        return "<div class='stat-card'>"
                + "<div class='s-label'>" + label + "</div>"
                + "<div class='s-value' id='" + valueId + "' data-target='" + target
                + "' data-value-type='" + type + "' style='color:var(--purple)'>0</div></div>";
    }

    // Formats a number with comma separators //
    private static String formatCount(long n) {
        return String.format("%,d", n);
    }

    // Formats a double to two decimal places for SVG coordinates //
    private static String fmt(double v) {
        return String.format("%.2f", v);
    }

    // Builds one HTML option element for a filter dropdown //
    private static String option(String value, String selected, String label) {
        String sel = value.equals(selected) ? " selected" : "";
        return "<option value='" + value + "'" + sel + ">" + label + "</option>";
    }

    // Builds year dropdown options with All Years as the default //
    private static String buildYearOptions(String selected, List<String> years) {
        StringBuilder html = new StringBuilder(option("all", selected, "All Years"));
        for (String year : years) {
            html.append(option(year, selected, year));
        }
        return html.toString();
    }

    // Validates a year filter against available database years //
    private static String sanitiseYear(String value, List<String> availableYears) {
        if (value == null || "all".equals(value)) {
            return "all";
        }
        for (String year : availableYears) {
            if (year.equals(value)) {
                return value;
            }
        }
        return "all";
    }

    // Validates a query parameter against an allowed list of values //
    private static String sanitiseParam(String value, String defaultValue, String[] allowed) {
        if (value == null) {
            return defaultValue;
        }
        for (String a : allowed) {
            if (a.equals(value)) {
                return value;
            }
        }
        return defaultValue;
    }

    // Escapes user or database text for safe embedding in HTML //
    private static String escapeHtml(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    // Holds all loaded data for one people dashboard render //
    private static class PeoplePageData {
        String groupBy;
        String hospital;
        String ejectedFilter;
        String year;
        String distTitle;
        String barTitle;
        List<PieSlice> pieSlices;
        List<BarHeight> barHeights;
        long totalPeople;
        long hospitalized;
        long ejected;
        double avgAge;
        Map<String, Long> distribution;
        List<TableRow> tableRows;
    }

    // One row in the detailed statistics table //
    private static class TableRow {
        String category;
        long count;
        long hospitalized;
        long ejected;
    }

    // One bar in the hospitalization rate chart //
    private static class BarHeight {
        final String label;
        final double rate;
        final int height;
        final String color;

        BarHeight(String label, double rate, int height, String color) {
            this.label = label;
            this.rate = rate;
            this.height = height;
            this.color = color;
        }
    }

    // One segment in the distribution pie chart //
    private static class PieSlice {
        final String label;
        final long count;
        final double startDeg;
        final double endDeg;
        final String color;

        PieSlice(String label, long count, double startDeg, double endDeg, String color) {
            this.label = label;
            this.count = count;
            this.startDeg = startDeg;
            this.endDeg = endDeg;
            this.color = color;
        }
    }
}
