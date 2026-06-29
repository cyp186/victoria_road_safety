package app;

/* Shared utility methods for Subtask A pages. */
public class PageUtils {

    /* Formats a long with comma separators. */
    public static String fmt(long n) {
        return String.format("%,d", n);
    }

    /* Formats a double to the given decimal places. */
    public static String fmt(double n, int dp) {
        return String.format("%." + dp + "f", n);
    }

    /* Returns the inline JS + tooltip element needed for animated charts and tooltips. */
    public static String chartJS() {
        return """
            <div class="chart-tooltip" id="chart-tooltip"></div>
            <script>
              (function () {
                // Animate bar/hbar entrances
                setTimeout(function () {
                  document.querySelectorAll('.chart-entrance').forEach(function (el) {
                    el.classList.remove('chart-entrance');
                  });
                }, 80);

                // Shared tooltip
                var tip = document.getElementById('chart-tooltip');
                document.querySelectorAll('.chart-hoverable').forEach(function (el) {
                  el.addEventListener('mouseenter', function () {
                    var label = el.dataset.label || '';
                    var val   = el.dataset.val   || '';
                    tip.textContent = val ? label + ': ' + val : label;
                    tip.classList.add('is-visible');
                  });
                  el.addEventListener('mousemove', function (e) {
                    tip.style.left = (e.clientX + 14) + 'px';
                    tip.style.top  = (e.clientY - 28) + 'px';
                  });
                  el.addEventListener('mouseleave', function () {
                    tip.classList.remove('is-visible');
                  });
                });

                // Accordion
                document.querySelectorAll('.acc-trigger').forEach(function (btn) {
                  btn.addEventListener('click', function () {
                    var isOpen = btn.classList.contains('open');
                    document.querySelectorAll('.acc-trigger').forEach(function (b) {
                      b.classList.remove('open');
                      if (b.nextElementSibling) b.nextElementSibling.classList.remove('open');
                    });
                    if (!isOpen) {
                      btn.classList.add('open');
                      if (btn.nextElementSibling) btn.nextElementSibling.classList.add('open');
                    }
                  });
                });
              })();
            </script>
            """;
    }

    /* Builds an SVG donut-chart path string for one segment. */
    public static String donutPath(double startPct, double endPct,
                                   double cx, double cy,
                                   double outerR, double innerR) {
        double startAngle = 2 * Math.PI * startPct - Math.PI / 2;
        double endAngle   = 2 * Math.PI * endPct   - Math.PI / 2;

        double x1o = cx + outerR * Math.cos(startAngle);
        double y1o = cy + outerR * Math.sin(startAngle);
        double x2o = cx + outerR * Math.cos(endAngle);
        double y2o = cy + outerR * Math.sin(endAngle);
        double x3i = cx + innerR * Math.cos(endAngle);
        double y3i = cy + innerR * Math.sin(endAngle);
        double x4i = cx + innerR * Math.cos(startAngle);
        double y4i = cy + innerR * Math.sin(startAngle);

        int largeArc = (endPct - startPct > 0.5) ? 1 : 0;

        return String.format(java.util.Locale.US,
            "M%.2f,%.2f A%.1f,%.1f 0 %d,1 %.2f,%.2f L%.2f,%.2f A%.1f,%.1f 0 %d,0 %.2f,%.2f Z",
            x1o, y1o, outerR, outerR, largeArc, x2o, y2o,
            x3i, y3i, innerR, innerR, largeArc, x4i, y4i);
    }

    /* Palette matching the site's purple CSS variables. */
    public static final String[] PIE_COLORS = {
        "#291380", "#583ec3", "#7d67d5", "#b9afdc", "#9b8fe0", "#1e0d5e"
    };

    /* Builds a full crash-pie-item HTML block (SVG donut + label). */
    public static String pieChart(double[] pcts, String[] labels, String title) {
        // Normalise so segments sum to 1.0
        double sum = 0;
        for (double p : pcts) sum += p;
        if (sum <= 0) sum = 1;

        StringBuilder sb = new StringBuilder();
        sb.append("<div class='landing-chart-card'>");
        sb.append("<h3 class='landing-chart-title'>").append(title).append("</h3>");
        sb.append("<div class='crash-pie-item'>");
        sb.append("<div class='pie-chart-wrap is-ready'>");
        sb.append("<div class='pie-chart-visual'>");
        sb.append("<svg class='pie-chart' viewBox='0 0 200 200' aria-label='")
          .append(title).append("'>");

        double cum = 0;
        StringBuilder legend = new StringBuilder("<div class='pie-legend'>");
        for (int i = 0; i < pcts.length; i++) {
            double p = pcts[i] / sum;
            String color = PIE_COLORS[i % PIE_COLORS.length];
            String lbl   = (labels != null && i < labels.length && labels[i] != null) ? labels[i] : "";
            int pctInt   = (int) Math.round(p * 100);
            if (p >= 0.005) {
                String path = donutPath(cum, cum + p, 100, 100, 88, 62);
                sb.append("<g class='pie-segment chart-hoverable' data-label='")
                  .append(lbl).append("' data-val='").append(pctInt).append("%'>")
                  .append("<path d='").append(path).append("' fill='").append(color).append("'/>")
                  .append("</g>");
            }
            legend.append("<span class='chart-hoverable' data-label='")
                  .append(lbl).append("' data-val='").append(pctInt).append("%'>")
                  .append("<i style='background:").append(color).append("'></i>")
                  .append("<span class='legend-label'>").append(lbl).append("</span>")
                  .append("<span class='legend-count'>").append(pctInt).append("%</span>")
                  .append("</span>");
            cum += p;
        }

        sb.append("</svg></div>");
        legend.append("</div>");
        sb.append(legend);
        sb.append("</div></div></div>");
        return sb.toString();
    }

    /* Renders one stat-card for the Overview Statistics grid. */
    public static String statCard(String label, String value, String changeText, String direction) {
        String cls = "up".equals(direction) ? "up" : "down".equals(direction) ? "down" : "";
        return "<div class='stat-card'>" +
            "<div class='s-label'>" + label + "</div>" +
            "<div class='s-value' style='color:var(--purple-dark)'>" + value + "</div>" +
            "<div class='s-change " + cls + "'>" + changeText + "</div>" +
            "</div>";
    }

    /* Renders one horizontal-bar row. */
    public static String hbarRow(String label, int widthPct, String display, String dataVal) {
        return "<div class='chart-hbar-row chart-hoverable' data-label='" + label + "' data-val='" + dataVal + "'>" +
            "<span class='chart-hbar-label'>" + label + "</span>" +
            "<div class='chart-hbar-track'>" +
            "<div class='chart-hbar-fill chart-entrance' style='width:" + widthPct + "%'></div>" +
            "</div>" +
            "<span class='chart-hbar-val'>" + display + "</span>" +
            "</div>";
    }

    /* Renders one risk KPI card for Page 3A. */
    public static String riskCard(String label, String value, String vs, String tagText,
                                  String riskLevel) {
        // riskLevel: "high", "low", "mod", or "" for neutral
        String cardClass = riskLevel.isEmpty() ? "" : " risk-" + riskLevel;
        String valClass  = riskLevel.isEmpty() ? "" : " risk-" + riskLevel;
        return "<div class='risk-card" + cardClass + "'>" +
            "<div class='rc-label'>" + label + "</div>" +
            "<div class='rc-value" + valClass + "'>" + value + "</div>" +
            "<div class='rc-vs'>" + vs + "</div>" +
            "<div class='rc-tag'>" + tagText + "</div>" +
            "</div>";
    }

    /* Percent-change helper: returns formatted string like +48% or -12%. */
    public static String pctChange(double filtered, double stateAvg) {
        if (stateAvg == 0) return "N/A";
        double pct = (filtered - stateAvg) / stateAvg * 100;
        return String.format("%+.0f%%", pct);
    }

    /* Risk level from a percentage change. */
    public static String riskLevel(double filtered, double stateAvg) {
        if (stateAvg == 0) return "";
        double pct = (filtered - stateAvg) / stateAvg * 100;
        if (pct > 20)  return "high";
        if (pct < -10) return "low";
        return "mod";
    }
}
