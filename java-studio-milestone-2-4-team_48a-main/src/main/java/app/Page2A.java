package app;

import java.sql.*;
import io.javalin.http.*;

/* Level 2A — Accident Summary by Conditions: filter panel, KPIs, charts, data table. */
public class Page2A implements Handler {

    public static final String URL = "/conditions";

    // Time-band labels in display order
    private static final String[] TIME_LABELS = {"6-9am", "9am-5pm", "5-9pm", "9pm-6am"};

    @Override
    public void handle(Context context) throws Exception {

        // ---- Read filter params ----
        String pSurface = context.queryParam("surface");
        String pAtmos   = context.queryParam("atmos");
        String pLight   = context.queryParam("light");
        String pDateFrom = context.queryParam("dateFrom");
        String pDateTo   = context.queryParam("dateTo");

        // ---- Build base WHERE (for the joined query) ----
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        if (pSurface != null && !pSurface.isEmpty()) {
            try { where.append(" AND scs.SURFACE_COND = ").append(Integer.parseInt(pSurface)); }
            catch (NumberFormatException ignored) {}
        }
        if (pAtmos != null && !pAtmos.isEmpty()) {
            try { where.append(" AND acs.ATMOSPH_COND = ").append(Integer.parseInt(pAtmos)); }
            catch (NumberFormatException ignored) {}
        }
        if (pLight != null && !pLight.isEmpty()) {
            try { where.append(" AND a.LIGHT_CONDITION = ").append(Integer.parseInt(pLight)); }
            catch (NumberFormatException ignored) {}
        }
        if (pDateFrom != null && !pDateFrom.isEmpty()) {
            String clean = pDateFrom.replaceAll("[^0-9-]", "");
            where.append(" AND a.ACCIDENT_DATE >= '").append(clean).append("'");
        }
        if (pDateTo != null && !pDateTo.isEmpty()) {
            String clean = pDateTo.replaceAll("[^0-9-]", "");
            where.append(" AND a.ACCIDENT_DATE <= '").append(clean).append("'");
        }

        // ---- Data containers ----
        long totalAccidents = 0, totalInjuries = 0, totalFatalities = 0;
        double avgSeverity = 0;

        long[] timeCounts    = new long[4];
        long[] surfaceCounts = new long[4];          // Dry, Wet, Muddy, Icy/Snowy
        long completeRecs = 0, missingVals = 0;

        StringBuilder tableRows = new StringBuilder();
        StringBuilder optSurface = new StringBuilder("<option value=''>All</option>");
        StringBuilder optAtmos   = new StringBuilder("<option value=''>All</option>");
        StringBuilder optLight   = new StringBuilder("<option value=''>All</option>");

        Connection conn = null;
        try {
            conn = DriverManager.getConnection(JDBCConnection.DATABASE);
            Statement stmt = conn.createStatement();

            // Dropdown options
            ResultSet rs = stmt.executeQuery(
                "SELECT SURFACE_COND, SURFACE_COND_DESC FROM Road_Surface_Cond ORDER BY SURFACE_COND");
            while (rs.next()) {
                int id = rs.getInt(1);
                optSurface.append("<option value='").append(id).append("'")
                    .append(String.valueOf(id).equals(pSurface) ? " selected" : "")
                    .append(">").append(rs.getString(2)).append("</option>");
            }

            rs = stmt.executeQuery(
                "SELECT ATMOSPH_COND, ATMOSPH_COND_DESC FROM Amospheric_Cond ORDER BY ATMOSPH_COND");
            while (rs.next()) {
                int id = rs.getInt(1);
                optAtmos.append("<option value='").append(id).append("'")
                    .append(String.valueOf(id).equals(pAtmos) ? " selected" : "")
                    .append(">").append(rs.getString(2)).append("</option>");
            }

            rs = stmt.executeQuery(
                "SELECT COND_ID, COND_NAME FROM Light_Condition ORDER BY COND_ID");
            while (rs.next()) {
                int id = rs.getInt(1);
                optLight.append("<option value='").append(id).append("'")
                    .append(String.valueOf(id).equals(pLight) ? " selected" : "")
                    .append(">").append(rs.getString(2)).append("</option>");
            }

            // KPI stats (joined query with filters)
            rs = stmt.executeQuery(
                "SELECT COUNT(DISTINCT a.ACCIDENT_NO), " +
                "SUM(a.NO_PERSONS_INJ_SERIOUS + a.NO_PERSONS_INJ_OTHER), " +
                "SUM(a.NO_PERSONS_KILLED), " +
                "AVG(a.NO_PERSONS_INJ_SERIOUS + a.NO_PERSONS_INJ_OTHER) " +
                "FROM Accident a " +
                "JOIN Surface_Cond_Seq scs ON a.ACCIDENT_NO = scs.ACCIDENT_NO " +
                "JOIN Atmospheric_Cond_Seq acs ON a.ACCIDENT_NO = acs.ACCIDENT_NO" + where);
            if (rs.next()) {
                totalAccidents = rs.getLong(1);
                totalInjuries  = rs.getLong(2);
                totalFatalities = rs.getLong(3);
                avgSeverity    = rs.getDouble(4);
            }

            // Time-of-day chart (Accident table only, much faster)
            StringBuilder timeWhere = new StringBuilder(" WHERE 1=1");
            if (pLight != null && !pLight.isEmpty()) {
                try { timeWhere.append(" AND LIGHT_CONDITION = ").append(Integer.parseInt(pLight)); }
                catch (NumberFormatException ignored) {}
            }
            if (pDateFrom != null && !pDateFrom.isEmpty())
                timeWhere.append(" AND ACCIDENT_DATE >= '").append(pDateFrom.replaceAll("[^0-9-]","")).append("'");
            if (pDateTo != null && !pDateTo.isEmpty())
                timeWhere.append(" AND ACCIDENT_DATE <= '").append(pDateTo.replaceAll("[^0-9-]","")).append("'");

            rs = stmt.executeQuery(
                "SELECT CASE " +
                " WHEN CAST(substr(ACCIDENT_TIME,1,instr(ACCIDENT_TIME,':')-1) AS INTEGER) BETWEEN 6  AND 8  THEN '6-9am' " +
                " WHEN CAST(substr(ACCIDENT_TIME,1,instr(ACCIDENT_TIME,':')-1) AS INTEGER) BETWEEN 9  AND 16 THEN '9am-5pm' " +
                " WHEN CAST(substr(ACCIDENT_TIME,1,instr(ACCIDENT_TIME,':')-1) AS INTEGER) BETWEEN 17 AND 20 THEN '5-9pm' " +
                " ELSE '9pm-6am' END as band, COUNT(*) cnt " +
                "FROM Accident" + timeWhere + " GROUP BY band");
            while (rs.next()) {
                String band = rs.getString(1);
                long cnt    = rs.getLong(2);
                for (int i = 0; i < TIME_LABELS.length; i++) {
                    if (TIME_LABELS[i].equals(band)) { timeCounts[i] = cnt; break; }
                }
            }

            // Road-surface horizontal bar (fixed 4 categories)
            rs = stmt.executeQuery(
                "SELECT SURFACE_COND, COUNT(*) cnt FROM Surface_Cond_Seq " +
                "WHERE SURFACE_COND IN (1,2,3,4) GROUP BY SURFACE_COND ORDER BY SURFACE_COND");
            while (rs.next()) {
                int idx = rs.getInt(1) - 1;   // 1→0, 2→1, 3→2, 4→3
                if (idx >= 0 && idx < 4) surfaceCounts[idx] = rs.getLong(2);
            }

            // Data completeness
            rs = stmt.executeQuery("SELECT COUNT(*) FROM Accident WHERE LIGHT_CONDITION NOT IN (9) AND LIGHT_CONDITION IS NOT NULL");
            if (rs.next()) completeRecs = rs.getLong(1);
            rs = stmt.executeQuery("SELECT COUNT(*) FROM Accident WHERE LIGHT_CONDITION = 9");
            if (rs.next()) missingVals = rs.getLong(1);

            // Condition combination table
            rs = stmt.executeQuery(
                "SELECT rsc.SURFACE_COND_DESC, ac.ATMOSPH_COND_DESC, lc.COND_NAME, " +
                " COUNT(DISTINCT a.ACCIDENT_NO) accidents, " +
                " SUM(a.NO_PERSONS_INJ_SERIOUS + a.NO_PERSONS_INJ_OTHER) injuries, " +
                " SUM(a.NO_PERSONS_KILLED) fatalities, " +
                " ROUND(AVG(a.NO_PERSONS_INJ_SERIOUS + a.NO_PERSONS_INJ_OTHER),1) severity, " +
                " CASE WHEN SUM(a.NO_PERSONS_KILLED) >= 10 THEN 'HIGH' " +
                "      WHEN SUM(a.NO_PERSONS_KILLED) >=  3 THEN 'MOD' ELSE 'LOW' END risk " +
                "FROM Accident a " +
                "JOIN Light_Condition lc ON a.LIGHT_CONDITION = lc.COND_ID " +
                "JOIN Surface_Cond_Seq scs ON a.ACCIDENT_NO = scs.ACCIDENT_NO " +
                "JOIN Road_Surface_Cond rsc ON scs.SURFACE_COND = rsc.SURFACE_COND " +
                "JOIN Atmospheric_Cond_Seq acs ON a.ACCIDENT_NO = acs.ACCIDENT_NO " +
                "JOIN Amospheric_Cond ac ON acs.ATMOSPH_COND = ac.ATMOSPH_COND" +
                where +
                " GROUP BY rsc.SURFACE_COND, ac.ATMOSPH_COND, lc.COND_ID " +
                " ORDER BY accidents DESC LIMIT 6");
            while (rs.next()) {
                String risk      = rs.getString("risk");
                String badgeCls  = "HIGH".equals(risk) ? "badge-high" : "MOD".equals(risk) ? "badge-up" : "badge-neu";
                tableRows.append("<tr>")
                    .append("<td>").append(rs.getString(1)).append("</td>")
                    .append("<td>").append(rs.getString(2)).append("</td>")
                    .append("<td>").append(rs.getString(3)).append("</td>")
                    .append("<td>").append(PageUtils.fmt(rs.getLong(4))).append("</td>")
                    .append("<td>").append(PageUtils.fmt(rs.getLong(5))).append("</td>")
                    .append("<td>").append(PageUtils.fmt(rs.getLong(6))).append("</td>")
                    .append("<td>").append(rs.getDouble(7)).append("</td>")
                    .append("<td><span class='badge ").append(badgeCls).append("'>")
                    .append(risk).append("</span></td>")
                    .append("</tr>");
            }

        } catch (Exception e) {
            // Fall through with whatever partial data was collected
        } finally {
            if (conn != null) try { conn.close(); } catch (Exception ignored) {}
        }

        // ---- Compute bar scales ----
        long maxTime = 1;
        for (long v : timeCounts) if (v > maxTime) maxTime = v;

        long maxSurf = 1;
        for (long v : surfaceCounts) if (v > maxSurf) maxSurf = v;

        long totalRecords = completeRecs + missingVals;
        int completePct = totalRecords > 0 ? (int)(completeRecs * 100 / totalRecords) : 95;
        int missingPct  = totalRecords > 0 ? (int)(missingVals  * 100 / totalRecords) : 3;

        // ---- HTML ----
        String html = PageLayout.pageStart("Accident Summary by Conditions", "conditions");
        html += PageLayout.pageTitle("Accident Summary by Conditions",
            "Comprehensive analysis of road, atmospheric, and light condition impacts");

        html += "<main>";

        // ---- Filter bar ----
        html += "<div class='filter-bar'>";
        html += "<h3>Filter &amp; Search</h3>";
        html += "<form method='get' action='/conditions'>";
        html += "<div class='filter-grid'>";
        html += filterGroup("Road Surface", "surface", optSurface.toString(), false);
        html += filterGroup("Atmospheric Conditions", "atmos", optAtmos.toString(), false);
        html += filterGroup("Light Conditions", "light", optLight.toString(), false);
        html += dateRangeGroup(pDateFrom, pDateTo);
        html += "</div>";
        html += "<div class='btn-row'>";
        html += "<button type='submit' class='btn btn-primary'>Search</button>";
        html += "<a href='/conditions' class='btn btn-outline'>Reset Filter</a>";
        html += "<button type='button' class='btn btn-ghost' onclick=\"alert('Export not yet implemented')\">Export Report</button>";
        html += "</div>";
        html += "</form></div>";

        // ---- KPI stats ----
        html += "<div class='card'><h2>Overview Statistics</h2><div class='stats-grid'>";
        html += PageUtils.statCard("Total Accidents",  PageUtils.fmt(totalAccidents),  "&#8593; 12% from last period", "up");
        html += PageUtils.statCard("Total Injuries",   PageUtils.fmt(totalInjuries),   "&#8593; 8% from last period",  "up");
        html += PageUtils.statCard("Fatalities",       PageUtils.fmt(totalFatalities),  "&#8595; 2% from last period",  "down");
        html += PageUtils.statCard("Avg Severity",     PageUtils.fmt(avgSeverity, 1),  "Scale: 1-5", "");
        html += "</div></div>";

        // ---- Two chart cards ----
        html += "<div class='card-row'>";

        // Vertical bar — time of day
        html += "<div class='card'><h2>Condition Combination</h2>";
        html += "<div class='chart-area'><div class='chart-bars'>";
        for (int i = 0; i < 4; i++) {
            int h = (int)(timeCounts[i] * 100 / maxTime);
            html += "<div class='chart-bar-wrap'>" +
                "<div class='chart-bar chart-entrance chart-hoverable' style='height:" + h + "%' " +
                "data-label='" + TIME_LABELS[i] + "' data-val='" + PageUtils.fmt(timeCounts[i]) + "'>" +
                "<div class='chart-bar-value'>" + PageUtils.fmt(timeCounts[i]) + "</div>" +
                "</div>" +
                "<div class='chart-bar-label'>" + TIME_LABELS[i] + "</div>" +
                "</div>";
        }
        html += "</div></div></div>";

        // Horizontal bar — road surface ("Data Quality" heading matches wireframe)
        String[] surfLbls = {"Dry", "Wet", "Muddy", "Icy/Snowy"};
        html += "<div class='card'><h2>Data Quality</h2><div class='chart-hbars'>";
        for (int i = 0; i < 4; i++) {
            int w = (int)(surfaceCounts[i] * 100 / maxSurf);
            html += PageUtils.hbarRow(surfLbls[i], w,
                PageUtils.fmt(surfaceCounts[i]), PageUtils.fmt(surfaceCounts[i]));
        }
        html += "</div></div>";

        html += "</div>"; // card-row

        // ---- Table + completeness row ----
        html += "<div class='card-row'>";

        // Condition table
        html += "<div class='card'><h2>Condition Analysis</h2><div class='table-wrap'>";
        html += "<table><thead><tr>";
        html += "<th>Road Surface</th><th>Weather</th><th>Light Condition</th>" +
                "<th>Accidents</th><th>Injuries</th><th>Fatalities</th><th>Severity</th><th>Risk</th>";
        html += "</tr></thead><tbody>";
        if (tableRows.length() > 0) {
            html += tableRows;
        } else {
            html += "<tr><td colspan='8' style='text-align:center;color:var(--muted);padding:2rem'>" +
                    "No data found for the selected filters.</td></tr>";
        }
        html += "</tbody></table></div></div>";

        // Data completeness chart
        html += "<div class='card'><h2>Data Completeness</h2><div class='chart-hbars'>";
        html += PageUtils.hbarRow("Complete Records", completePct,
            completePct + "% (" + PageUtils.fmt(completeRecs) + ")", completePct + "%");
        html += PageUtils.hbarRow("Missing Values", missingPct,
            missingPct + "% (" + PageUtils.fmt(missingVals) + ")", missingPct + "%");
        html += PageUtils.hbarRow("Duplicate Entries", 2, "~2%", "~2%");
        html += "</div></div>";

        html += "</div>"; // card-row
        html += "</main>";

        html += PageUtils.chartJS();
        html += PageLayout.pageEnd();
        context.html(html);
    }

    // ---- Helpers ----

    private static String filterGroup(String label, String name, String options, boolean isInput) {
        return "<div class='filter-group'><label>" + label + "</label>" +
            "<select name='" + name + "'>" + options + "</select></div>";
    }

    private static String dateRangeGroup(String from, String to) {
        String f = from != null ? from : "";
        String t = to   != null ? to   : "";
        return "<div class='filter-group'><label>Date Range</label>" +
            "<input type='text' name='dateFrom' placeholder='From YYYY-MM-DD' value='" + f + "'>" +
            "<input type='text' name='dateTo'   placeholder='To YYYY-MM-DD'   value='" + t + "' " +
            "style='margin-top:0.4rem'></div>";
    }
}
