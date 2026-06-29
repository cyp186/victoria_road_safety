package app;

import java.sql.*;
import io.javalin.http.*;

/* Level 3A — Condition Risk Analysis & Insights: filter panel, risk KPI cards, road-type table. */
public class Page3A implements Handler {

    public static final String URL = "/atmospheric";

    // Pre-computed state averages from the full dataset
    private static final double STATE_INJURY_RATE   = 1.278;   // injuries per accident
    private static final double STATE_FATALITY_RATE = 0.01779; // fatalities per accident
    private static final double STATE_SEVERITY_RATE = 0.4675;  // serious injuries per accident
    private static final double STATE_TOTAL_RATE    = 1.295;   // (injuries + killed) per accident

    @Override
    public void handle(Context context) throws Exception {

        // ---- Filter params ----
        String pSurface = context.queryParam("surface");
        String pAtmos   = context.queryParam("atmos");
        String pLight   = context.queryParam("light");
        String pCompare = context.queryParam("compare"); // "state" (default) or "lga"

        // Default scenario: Wet + Raining + Dark (no street lights) when nothing selected
        boolean hasFilter = (pSurface != null && !pSurface.isEmpty())
                         || (pAtmos   != null && !pAtmos.isEmpty())
                         || (pLight   != null && !pLight.isEmpty());

        if (!hasFilter) {
            pSurface = "2"; // Wet
            pAtmos   = "2"; // Raining
            pLight   = "5"; // Dark no street lights
        }

        // ---- Build WHERE ----
        StringBuilder where = new StringBuilder(
            " JOIN Surface_Cond_Seq scs ON a.ACCIDENT_NO = scs.ACCIDENT_NO " +
            " JOIN Atmospheric_Cond_Seq acs ON a.ACCIDENT_NO = acs.ACCIDENT_NO " +
            " WHERE 1=1");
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

        // ---- Data ----
        long   fAccidents  = 0, fInjuries = 0, fFatalities = 0, fSeriousInj = 0;
        double fInjRate = 0, fFatRate = 0, fSevRate = 0, fTotalRate = 0;

        StringBuilder tableRows = new StringBuilder();
        StringBuilder optSurface = new StringBuilder("<option value=''>All</option>");
        StringBuilder optAtmos   = new StringBuilder("<option value=''>All</option>");
        StringBuilder optLight   = new StringBuilder("<option value=''>All</option>");
        String selectedSurfaceDesc = "Wet";
        String selectedAtmosDesc   = "Raining";
        String selectedLightDesc   = "Dark no street lights";

        Connection conn = null;
        try {
            conn = DriverManager.getConnection(JDBCConnection.DATABASE);
            Statement stmt = conn.createStatement();

            // Dropdowns
            ResultSet rs = stmt.executeQuery(
                "SELECT SURFACE_COND, SURFACE_COND_DESC FROM Road_Surface_Cond ORDER BY SURFACE_COND");
            while (rs.next()) {
                int id = rs.getInt(1);
                boolean sel = String.valueOf(id).equals(pSurface);
                if (sel) selectedSurfaceDesc = rs.getString(2);
                optSurface.append("<option value='").append(id).append("'")
                    .append(sel ? " selected" : "")
                    .append(">").append(rs.getString(2)).append("</option>");
            }

            rs = stmt.executeQuery(
                "SELECT ATMOSPH_COND, ATMOSPH_COND_DESC FROM Amospheric_Cond ORDER BY ATMOSPH_COND");
            while (rs.next()) {
                int id = rs.getInt(1);
                boolean sel = String.valueOf(id).equals(pAtmos);
                if (sel) selectedAtmosDesc = rs.getString(2);
                optAtmos.append("<option value='").append(id).append("'")
                    .append(sel ? " selected" : "")
                    .append(">").append(rs.getString(2)).append("</option>");
            }

            rs = stmt.executeQuery(
                "SELECT COND_ID, COND_NAME FROM Light_Condition ORDER BY COND_ID");
            while (rs.next()) {
                int id = rs.getInt(1);
                boolean sel = String.valueOf(id).equals(pLight);
                if (sel) selectedLightDesc = rs.getString(2);
                optLight.append("<option value='").append(id).append("'")
                    .append(sel ? " selected" : "")
                    .append(">").append(rs.getString(2)).append("</option>");
            }

            // Filtered risk metrics
            rs = stmt.executeQuery(
                "SELECT COUNT(DISTINCT a.ACCIDENT_NO), " +
                " SUM(a.NO_PERSONS_INJ_SERIOUS + a.NO_PERSONS_INJ_OTHER), " +
                " SUM(a.NO_PERSONS_KILLED), " +
                " SUM(a.NO_PERSONS_INJ_SERIOUS) " +
                "FROM Accident a" + where);
            if (rs.next()) {
                fAccidents   = rs.getLong(1);
                fInjuries    = rs.getLong(2);
                fFatalities  = rs.getLong(3);
                fSeriousInj  = rs.getLong(4);
            }
            if (fAccidents > 0) {
                fInjRate   = (double) fInjuries    / fAccidents;
                fFatRate   = (double) fFatalities  / fAccidents;
                fSevRate   = (double) fSeriousInj  / fAccidents;
                fTotalRate = (double)(fInjuries + fFatalities) / fAccidents;
            }

            // Road-type risk table
            rs = stmt.executeQuery(
                "SELECT a.ROAD_TYPE, " +
                " CASE WHEN a.SPEED_ZONE >= 100 THEN '100+ km/h' " +
                "      WHEN a.SPEED_ZONE >= 80  THEN '80-100 km/h' " +
                "      WHEN a.SPEED_ZONE >= 60  THEN '60-80 km/h' " +
                "      ELSE '< 60 km/h' END spd, " +
                " COUNT(DISTINCT a.ACCIDENT_NO) incidents, " +
                " SUM(a.NO_PERSONS_KILLED) fatalities, " +
                " ROUND(AVG(a.NO_PERSONS_INJ_SERIOUS + a.NO_PERSONS_INJ_OTHER),1) severity " +
                "FROM Accident a" + where +
                " AND a.ROAD_TYPE IS NOT NULL AND a.ROAD_TYPE != '' " +
                " GROUP BY a.ROAD_TYPE ORDER BY incidents DESC LIMIT 4");

            int rank = 1;
            while (rs.next()) {
                String roadType  = rs.getString(1);
                String speedBand = rs.getString(2);
                long   incidents = rs.getLong(3);
                long   fatals    = rs.getLong(4);
                double severity  = rs.getDouble(5);

                // vs avg: compare this road type's severity to state average
                double vsAvg = (severity - STATE_INJURY_RATE) / STATE_INJURY_RATE * 100;
                String vsStr = String.format("%+.0f%%", vsAvg);
                String vsCls = vsAvg > 20 ? "vs-high" : vsAvg > 0 ? "vs-mod" : "vs-low";

                tableRows.append("<tr>")
                    .append("<td>").append(rank++).append("</td>")
                    .append("<td>").append(capitalize(roadType)).append("</td>")
                    .append("<td>").append(speedBand).append("</td>")
                    .append("<td>").append(PageUtils.fmt(incidents)).append("</td>")
                    .append("<td class='").append(vsCls).append("'>").append(vsStr).append("</td>")
                    .append("<td>").append(severity).append("</td>")
                    .append("<td>").append(fatals).append("</td>")
                    .append("</tr>");
            }

        } catch (Exception ignored) {
        } finally {
            if (conn != null) try { conn.close(); } catch (Exception ignored) {}
        }

        // ---- Risk card values ----
        String injPct = PageUtils.pctChange(fInjRate,   STATE_INJURY_RATE);
        String fatPct = PageUtils.pctChange(fFatRate,   STATE_FATALITY_RATE);
        String sevPct = PageUtils.pctChange(fSevRate,   STATE_SEVERITY_RATE);
        String totPct = PageUtils.pctChange(fTotalRate, STATE_TOTAL_RATE);

        String injLevel = PageUtils.riskLevel(fInjRate,   STATE_INJURY_RATE);
        String fatLevel = PageUtils.riskLevel(fFatRate,   STATE_FATALITY_RATE);
        String sevLevel = PageUtils.riskLevel(fSevRate,   STATE_SEVERITY_RATE);
        String totLevel = PageUtils.riskLevel(fTotalRate, STATE_TOTAL_RATE);

        String injTag = riskTag(injLevel, fInjRate,  STATE_INJURY_RATE);
        String fatTag = riskTag(fatLevel, fFatRate,  STATE_FATALITY_RATE);
        String sevTag = riskTag(sevLevel, fSevRate,  STATE_SEVERITY_RATE);
        String totTag = riskTag(totLevel, fTotalRate,STATE_TOTAL_RATE);


        // ---- HTML ----
        String html = PageLayout.pageStart("Condition Risk Analysis", "atmospheric");
        html += PageLayout.pageTitle("Condition Risk Analysis &amp; Insights",
            "Compare selected environmental conditions against the Victoria state average");

        html += "<main>";

        // Filter bar
        html += "<div class='filter-bar'>";
        html += "<h3>Filter &amp; Search</h3>";
        html += "<form method='get' action='/atmospheric'>";
        html += "<div class='filter-grid'>";
        html += "<div class='filter-group'><label>Road Surface</label>" +
                "<select name='surface'>" + optSurface + "</select></div>";
        html += "<div class='filter-group'><label>Atmospheric Conditions</label>" +
                "<select name='atmos'>" + optAtmos + "</select></div>";
        html += "<div class='filter-group'><label>Light Conditions</label>" +
                "<select name='light'>" + optLight + "</select></div>";
        html += "<div class='filter-group'><label>Compare Against</label>" +
                "<select name='compare'>" +
                "<option value='state'" + ("state".equals(pCompare) || pCompare == null ? " selected" : "") + ">Victoria State Average</option>" +
                "</select></div>";
        html += "</div>";
        html += "<div class='btn-row'>";
        html += "<button type='submit' class='btn btn-primary'>Analyze Now</button>";
        html += "<a href='/atmospheric' class='btn btn-outline'>Reset</a>";
        html += "</div>";
        html += "</form></div>";

        // Scenario banner
        html += "<div class='card' style='background:var(--bg-section);border-color:var(--purple-muted)'>";
        html += "<p style='font-size:0.85rem;color:var(--text-secondary)'>Showing risk for: " +
                "<strong>" + selectedSurfaceDesc + " road + " + selectedAtmosDesc + " + " + selectedLightDesc + "</strong> &nbsp;·&nbsp; " +
                PageUtils.fmt(fAccidents) + " accidents analysed</p>";
        html += "</div>";

        // Risk comparison cards
        html += "<div class='card'>";
        html += "<h2>Risk Comparison to State Average</h2>";
        html += "<div class='risk-grid'>";
        html += PageUtils.riskCard("Accident Rate",
            totPct,
            "vs state avg " + String.format("%.2f", STATE_TOTAL_RATE) + " casualties/accident",
            totTag, totLevel);
        html += PageUtils.riskCard("Injury Rate",
            String.format("%.2f", fInjRate),
            "vs state avg " + String.format("%.2f", STATE_INJURY_RATE) + " &nbsp; " + injPct,
            injTag, injLevel);
        html += PageUtils.riskCard("Severity Score",
            String.format("%.2f", fSevRate),
            "vs state avg " + String.format("%.2f", STATE_SEVERITY_RATE) + " &nbsp; " + sevPct,
            sevTag, sevLevel);
        html += PageUtils.riskCard("Fatality Rate",
            String.format("%.4f", fFatRate),
            "vs state avg " + String.format("%.4f", STATE_FATALITY_RATE) + " &nbsp; " + fatPct,
            fatTag, fatLevel);
        html += "</div></div>";

        // Road type risk table
        html += "<div class='card'>";
        html += "<h2>Highest Risk Road Types (in selected conditions)</h2>";
        html += "<div class='table-wrap'><table><thead><tr>";
        html += "<th>Rank</th><th>Road Type</th><th>Speed Limit</th>" +
                "<th>Incidents</th><th>vs Avg</th><th>Severity</th><th>Fatalities</th>";
        html += "</tr></thead><tbody>";
        if (tableRows.length() > 0) {
            html += tableRows;
        } else {
            html += "<tr><td colspan='7' style='text-align:center;color:var(--muted);padding:2rem'>" +
                    "No data for the selected conditions.</td></tr>";
        }
        html += "</tbody></table></div></div>";

        html += "</main>";
        html += PageUtils.chartJS();
        html += PageLayout.pageEnd();
        context.html(html);
    }

    private static String riskTag(String level, double filtered, double avg) {
        double pct = avg > 0 ? (filtered - avg) / avg * 100 : 0;
        if ("high".equals(level)) return String.format("High risk combination (+%.0f%%)", Math.abs(pct));
        if ("low".equals(level))  return String.format("Below state average (%.0f%%)", pct);
        return String.format("Moderate elevation (+%.0f%%)", Math.abs(pct));
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return s.charAt(0) + s.substring(1).toLowerCase();
    }
}
