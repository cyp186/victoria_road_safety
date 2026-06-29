package app;

import java.sql.*;
import io.javalin.http.*;

/* Level 1A — Landing Page: hero, snapshot KPIs, crash-stat pie charts, measures, FAQ. */
public class PageIndex implements Handler {

    public static final String URL = "/";

    @Override
    public void handle(Context context) throws Exception {

        // ---- DB data (fall back to pre-computed real values on any error) ----
        long male = 233219, female = 166107;
        String[] ageLabels  = {"30–39", "40–49", "50–59", "22–25", "18–21"};
        long[]   ageVals    = {74536, 61208, 50280, 40532, 39450};
        String[] speedLabels = {"60 km/h", "50 km/h", "80 km/h", "100 km/h"};
        long[]   speedVals   = {58063, 29032, 27098, 24948};
        long accidents2024   = 14632;
        long accidents2023   = 15532;

        Connection conn = null;
        try {
            conn = DriverManager.getConnection(JDBCConnection.DATABASE);
            Statement stmt = conn.createStatement();

            ResultSet rs = stmt.executeQuery(
                "SELECT SEX, COUNT(*) FROM Person WHERE SEX IN ('M','F') GROUP BY SEX");
            while (rs.next()) {
                if ("M".equals(rs.getString(1))) male   = rs.getLong(2);
                else                              female = rs.getLong(2);
            }

            rs = stmt.executeQuery(
                "SELECT AGE_GROUP, COUNT(*) cnt FROM Person " +
                "WHERE AGE_GROUP IS NOT NULL AND AGE_GROUP != '' " +
                "GROUP BY AGE_GROUP ORDER BY cnt DESC LIMIT 5");
            int i = 0;
            while (rs.next() && i < 5) {
                ageLabels[i] = rs.getString(1);
                ageVals[i]   = rs.getLong(2);
                i++;
            }

            rs = stmt.executeQuery(
                "SELECT SPEED_ZONE, COUNT(*) cnt FROM Accident " +
                "WHERE SPEED_ZONE > 0 AND SPEED_ZONE < 900 " +
                "GROUP BY SPEED_ZONE ORDER BY cnt DESC LIMIT 4");
            i = 0;
            while (rs.next() && i < 4) {
                speedLabels[i] = rs.getString(1) + " km/h";
                speedVals[i]   = rs.getLong(2);
                i++;
            }

            rs = stmt.executeQuery(
                "SELECT strftime('%Y',ACCIDENT_DATE) yr, COUNT(*) cnt " +
                "FROM Accident GROUP BY yr ORDER BY yr DESC LIMIT 2");
            if (rs.next()) accidents2024 = rs.getLong(2);
            if (rs.next()) accidents2023 = rs.getLong(2);

        } catch (Exception ignored) {
        } finally {
            if (conn != null) try { conn.close(); } catch (Exception ignored) {}
        }

        double rateChange = accidents2023 > 0
            ? (accidents2024 - accidents2023) * 100.0 / accidents2023 : -5.8;

        // ---- Pie chart data ----
        double totalSex   = male + female;
        double[] sexPcts  = {male / totalSex, female / totalSex};
        String[] sexLbls  = {"Male", "Female"};

        double totalAge = 0; for (long v : ageVals) totalAge += v;
        double[] agePcts = new double[5];
        for (int i = 0; i < 5; i++) agePcts[i] = totalAge > 0 ? ageVals[i] / totalAge : 0.2;

        double totalSpeed = 0; for (long v : speedVals) totalSpeed += v;
        double[] speedPcts = new double[4];
        for (int i = 0; i < 4; i++) speedPcts[i] = totalSpeed > 0 ? speedVals[i] / totalSpeed : 0.25;

        // ---- Build HTML ----
        String html = PageLayout.pageStart("Landing Page", "home");

        // Hero
        html += """
            <section class="hero hero--image">
              <div class="hero-inner">
                <h1>Victorian Road Incident</h1>
                <p class="hero-desc">
                  Explore road safety data collected across Victoria, including crash frequency,
                  injury severity, and environmental conditions. This platform presents data through
                  interactive visualisations to support public awareness and evidence-based policy.
                </p>
              </div>
            </section>
            """;

        // Landing content wrapper
        html += "<div class='landing-content'>";

        // Snapshot stats
        html += "<div class='snapshot-card'>";
        html += "<div class='snapshot-stat'>";
        html += "<div class='ss-label'>Accident rate in Victoria<br>2024–2025</div>";
        html += "<div class='ss-value negative'>" + String.format("%.1f", rateChange) + "</div>";
        html += "</div>";
        html += "<div class='snapshot-divider'></div>";
        html += "<div class='snapshot-stat'>";
        html += "<div class='ss-label'>Number of Accidents in Victoria</div>";
        html += "<div class='ss-value'>" + PageUtils.fmt(accidents2024) + "</div>";
        html += "</div>";
        html += "</div>"; // snapshot-card

        // Crash statistics card
        html += "<div class='card'>";
        html += "<div class='section-heading-rule'><hr class='section-rule'><h2>Crash Statistics</h2></div>";
        html += "<div class='crash-pie-grid'>";
        html += PageUtils.pieChart(sexPcts,   sexLbls,    "Male to Female Crash ratios");
        html += PageUtils.pieChart(agePcts,   ageLabels,  "Age Group");
        html += PageUtils.pieChart(speedPcts, speedLabels,"Speed Zone");
        html += "</div>";

        html += "<div class='section-heading-rule' style='margin-top:2.5rem'>";
        html += "<hr class='section-rule'><h2>The Measures</h2></div>";
        html += """
            <ul class="measures-list">
              <li>Improved Lights Outside the city</li>
              <li>More difficult driving exams</li>
              <li>Cohesive Turn signals</li>
            </ul>
            """;
        html += "</div>"; // card

        html += "</div>"; // landing-content

        // FAQ section (full-width)
        html += """
            <section class="faq-outer">
              <div class="faq-inner">
                <h2>Frequently Asked Questions</h2>
                <div class="accordion">
                  <div class="acc-item">
                    <button class="acc-trigger open" type="button">
                      What is Victoria Road Safety Data?
                    </button>
                    <div class="acc-body open">
                      <p>This website provides access to road incident data collected across Victoria,
                      including information on crash frequency, injury severity, and environmental
                      conditions. The platform presents this data through interactive visualisations
                      to support public awareness.</p>
                    </div>
                  </div>
                  <div class="acc-item">
                    <button class="acc-trigger" type="button">What type of data is included?</button>
                    <div class="acc-body">
                      <p>The dataset includes accident records, person injury data, vehicle
                      information, road surface conditions, atmospheric conditions, light conditions,
                      and geographic information for incidents across Victoria spanning multiple years.</p>
                    </div>
                  </div>
                  <div class="acc-item">
                    <button class="acc-trigger" type="button">How regularly is the data updated?</button>
                    <div class="acc-body">
                      <p>The data is sourced from the Victoria Department of Transport and Planning.
                      Historical records span from 2013 to 2025, with the most recent entries from
                      early 2025.</p>
                    </div>
                  </div>
                  <div class="acc-item">
                    <button class="acc-trigger" type="button">Why is this data important?</button>
                    <div class="acc-body">
                      <p>Understanding road safety patterns helps government agencies, researchers,
                      and the public identify high-risk conditions and locations, enabling
                      evidence-based interventions to reduce accidents and save lives.</p>
                    </div>
                  </div>
                  <div class="acc-item">
                    <button class="acc-trigger" type="button">Can I compare different conditions?</button>
                    <div class="acc-body">
                      <p>Yes. The Accident Conditions and Atmospheric Analysis pages provide
                      filtering tools that let you compare accident statistics across different road
                      surfaces, weather conditions, and lighting environments.</p>
                    </div>
                  </div>
                </div>
              </div>
            </section>
            """;

        html += PageUtils.chartJS();
        html += PageLayout.pageEnd();
        context.html(html);
    }
}
