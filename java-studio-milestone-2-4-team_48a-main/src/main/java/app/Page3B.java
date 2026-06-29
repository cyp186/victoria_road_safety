package app;

/**
 * Page for the Deep People Dimension Analysis of the project.
 * Displays advanced filters, discovery charts, trend analysis, a risk comparison table,
 * and filter-driven insight summaries.
 * @author Chanyong Park, email: s4021263@rmit.edu.vn
 */

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import io.javalin.http.Context;
import io.javalin.http.Handler;

// Level 3B deep people analysis page: filters, discovery charts, trend, risk table, and insights //
public class Page3B implements Handler {

    public static final String URL = "/peopleanalysis";

    // Chart colour palette shared across Page3B visualisations //
    private static final String DARK_BAR = "#291380";
    private static final String LIGHT_BAR = "#D4CCEF";

    private static final String COLOR_SERIOUS = "#5c3dab";
    private static final String COLOR_OTHER = "#9b8fd4";
    private static final String COLOR_NOT_INJURED = "#D4CCEF";

    private static final int VBAR_PLOT_HEIGHT = 160;

    private static final String[] AGE_BUCKET_SQL = {
        "p.AGE_GROUP IN ('18-21','22-25')",
        "p.AGE_GROUP IN ('26-29','30-39')",
        "p.AGE_GROUP = '40-49'",
        "p.AGE_GROUP = '50-59'",
        "p.AGE_GROUP IN ('60-64','65-69')",
        "p.AGE_GROUP = '70+'"
    };

    private static volatile boolean indexesEnsured = false;

    // Main handler: reads filters, loads analysis data, and renders the dashboard //
    @Override
    public void handle(Context context) {
        String age = sanitiseParam(context.queryParam("age"), "all",
                new String[] { "all", "18-25", "26-35", "36-45", "46-55", "56-65", "66+" });
        String roadUser = sanitiseParam(context.queryParam("roadUser"), "all",
                new String[] { "all", "driver", "passenger", "pedestrian", "cyclist", "motorcyclist" });
        String injury = sanitiseParam(context.queryParam("injury"), "all",
                new String[] { "all", "fatality", "serious", "other", "not_injured" });
        String hospital = sanitiseParam(context.queryParam("hospital"), "all",
                new String[] { "all", "yes", "no" });
        String dateFrom = context.queryParam("dateFrom");
        String dateTo = context.queryParam("dateTo");

        AnalysisData data;
        try {
            data = loadData(age, roadUser, injury, hospital, dateFrom, dateTo);
        } catch (Exception e) {
            data = null;
        }

        String displayFrom = dateFrom != null ? dateFrom : "";
        String displayTo = dateTo != null ? dateTo : "";
        String dateError = null;
        if (data != null && !data.invalidDateRange) {
            if (data.dateFrom != null) {
                displayFrom = formatDateDisplay(data.dateFrom);
            }
            if (data.dateTo != null) {
                displayTo = formatDateDisplay(data.dateTo);
            }
        } else if (data != null && data.invalidDateRange) {
            dateError = dateRangeErrorMessage(dateFrom, dateTo, data.dateFrom, data.dateTo);
        }

        String html = PageLayout.pageStart("People Analysis", "peopleanalysis");
        html += PageLayout.pageTitle(
                "Deep People Dimension Analysis",
                "Multi-dimensional analysis correlating age, gender, road user type, and injury severity.");

        html += "<main class='people-analysis'>";
        html += buildFilterForm(age, roadUser, injury, hospital, displayFrom, displayTo, dateError);
        if (data == null) {
            html += "<div class='card'><p class='db-placeholder'>Database error. Could not load data.</p></div>";
        } else {
            html += buildChartsGrid(data);
            html += buildTrendChartCard(data.trendPoints, data.dateFrom, data.dateTo);
            html += buildRiskTableCard(data.riskRows, data.dateFrom, data.dateTo);
        }
        html += buildInsightsSection(data, age, roadUser, injury, hospital);
        html += "</main>";
        html += PageUtils.chartJS();
        html += PAGE3B_SCRIPTS;
        html += PageLayout.pageEnd();
        context.html(html);
    }

    // Opens a database connection and loads all chart, table, and insight data //
    private static AnalysisData loadData(String age, String roadUser, String injury, String hospital,
            String dateFrom, String dateTo) throws Exception {
        AnalysisData data = new AnalysisData();
        Connection connection = DriverManager.getConnection(JDBCConnection.DATABASE);
        try {
            ensureIndexes(connection);
            Statement statement = connection.createStatement();
            statement.setQueryTimeout(60);
            data.dateFrom = sanitiseDate(dateFrom);
            data.dateTo = sanitiseDate(dateTo);
            if (isInvalidDateSubmission(dateFrom, dateTo, data.dateFrom, data.dateTo)) {
                return createEmptyAnalysisData(true);
            }

            if (data.dateFrom != null || data.dateTo != null) {
                createFilteredTempTable(statement, age, roadUser, injury, hospital,
                        data.dateFrom, data.dateTo);
                try {
                    populateFromFilteredTable(statement, data, age, roadUser);
                } finally {
                    statement.execute("DROP TABLE IF EXISTS pa_filtered");
                }
            } else {
                String personWhere = whereClause(personConditions(age, roadUser, injury, hospital));
                populateFromPersonTable(statement, data, age, roadUser, personWhere);
            }
        } finally {
            connection.close();
        }
        return data;
    }

    // Creates SQLite indexes once per JVM to speed up date-filtered queries //
    private static void ensureIndexes(Connection connection) throws Exception {
        if (indexesEnsured) {
            return;
        }
        synchronized (Page3B.class) {
            if (indexesEnsured) {
                return;
            }
            try (Statement statement = connection.createStatement()) {
                statement.execute("CREATE INDEX IF NOT EXISTS idx_accident_date ON Accident(ACCIDENT_DATE)");
                statement.execute("CREATE INDEX IF NOT EXISTS idx_accident_no ON Accident(ACCIDENT_NO)");
                statement.execute("CREATE INDEX IF NOT EXISTS idx_person_accident_no ON Person(ACCIDENT_NO)");
            }
            indexesEnsured = true;
        }
    }

    // Populates analysis data with direct Person-table queries (no date filter) //
    private static void populateFromPersonTable(Statement statement, AnalysisData data,
            String age, String roadUser, String personWhere) throws Exception {
        CohortSummary summary = queryCohortSummary(statement, personWhere);
        List<GroupStats> roadUserStats = queryGroupStats(statement, personWhere, roadUserExpr(), "road_user");
        List<GroupStats> ageStats = queryGroupStats(statement, personWhere, ageGroupExpr(), "age_group");
        List<GroupStats> genderStats = queryGroupStats(statement, personWhere, genderExpr(), "gender");

        data.riskRows = buildRiskRows(roadUserStats, summary);
        data.elevatedRoadUsers = buildOutlierRows(roadUserStats, summary);
        data.seriousInjuryChart = buildSeriousInjuryChart(
                age, roadUser, roadUserStats, ageStats, genderStats, summary);
        data.hospRateChart = buildHospRateChart(
                age, roadUser, roadUserStats, ageStats, genderStats, summary);
        data.injuryMix = injuryMixFromGroupStats(roadUserStats);
        data.trendPoints = queryTrend(statement, personWhere);
        data.summary = summary;
    }

    // Populates analysis data from the materialised temp table used for date filters //
    private static void populateFromFilteredTable(Statement statement, AnalysisData data,
            String age, String roadUser) throws Exception {
        CohortSummary summary = queryCohortSummaryFiltered(statement);
        List<GroupStats> roadUserStats = queryGroupStatsFiltered(statement, "road_user", "road_user");
        List<GroupStats> ageStats = queryGroupStatsFiltered(statement, "age_group", "age_group");
        List<GroupStats> genderStats = queryGroupStatsFiltered(statement, "gender", "gender");

        data.riskRows = buildRiskRows(roadUserStats, summary);
        data.elevatedRoadUsers = buildOutlierRows(roadUserStats, summary);
        data.seriousInjuryChart = buildSeriousInjuryChart(
                age, roadUser, roadUserStats, ageStats, genderStats, summary);
        data.hospRateChart = buildHospRateChart(
                age, roadUser, roadUserStats, ageStats, genderStats, summary);
        data.injuryMix = injuryMixFromGroupStats(roadUserStats);
        data.trendPoints = queryTrendFiltered(statement);
        data.summary = summary;
    }

    // Builds a temp table of filtered people rows for fast repeated aggregations //
    private static void createFilteredTempTable(Statement statement, String age, String roadUser,
            String injury, String hospital, String dateFrom, String dateTo) throws Exception {
        statement.execute("DROP TABLE IF EXISTS pa_filtered");
        List<String> conditions = personConditions(age, roadUser, injury, hospital);
        conditions.add("a.ACCIDENT_DATE IS NOT NULL");
        if (dateFrom != null) {
            conditions.add("a.ACCIDENT_DATE >= '" + dateFrom + "'");
        }
        if (dateTo != null) {
            conditions.add("a.ACCIDENT_DATE <= '" + dateTo + "'");
        }
        String sql = "CREATE TEMP TABLE pa_filtered AS SELECT "
                + roadUserExpr() + " AS road_user, "
                + ageGroupExpr() + " AS age_group, "
                + genderExpr() + " AS gender, "
                + ageMidpointExpr() + " AS age_mid, "
                + "p.INJ_LEVEL AS inj_level, "
                + "p.TAKEN_HOSPITAL AS taken_hospital, "
                + "strftime('%Y', a.ACCIDENT_DATE) AS acc_year "
                + "FROM Person p "
                + "LEFT JOIN Road_User ru ON p.ROAD_USER_TYPE = ru.ROAD_USER_TYPE "
                + "INNER JOIN Accident a ON p.ACCIDENT_NO = a.ACCIDENT_NO "
                + whereClause(conditions);
        statement.execute(sql);
    }

    // Loads cohort-wide totals for hospitalisation, serious injury, and fatalities //
    private static CohortSummary queryCohortSummary(Statement statement, String personWhere) throws Exception {
        String sql = "SELECT COUNT(*) AS total, "
                + "SUM(CASE WHEN p.TAKEN_HOSPITAL = 'Y' THEN 1 ELSE 0 END) AS hospitalized, "
                + "SUM(CASE WHEN p.INJ_LEVEL = 2 THEN 1 ELSE 0 END) AS serious, "
                + "SUM(CASE WHEN p.INJ_LEVEL = 1 THEN 1 ELSE 0 END) AS fatalities "
                + "FROM Person p " + personWhere;
        ResultSet rs = statement.executeQuery(sql);
        CohortSummary summary = new CohortSummary();
        if (rs.next()) {
            summary.total = rs.getLong("total");
            summary.hospitalized = rs.getLong("hospitalized");
            summary.serious = rs.getLong("serious");
            summary.fatalities = rs.getLong("fatalities");
        }
        return summary;
    }

    // Loads cohort-wide totals from the date-filtered temp table //
    private static CohortSummary queryCohortSummaryFiltered(Statement statement) throws Exception {
        String sql = """
            SELECT COUNT(*) AS total,
                SUM(CASE WHEN taken_hospital = 'Y' THEN 1 ELSE 0 END) AS hospitalized,
                SUM(CASE WHEN inj_level = 2 THEN 1 ELSE 0 END) AS serious,
                SUM(CASE WHEN inj_level = 1 THEN 1 ELSE 0 END) AS fatalities
            FROM pa_filtered""";
        ResultSet rs = statement.executeQuery(sql);
        CohortSummary summary = new CohortSummary();
        if (rs.next()) {
            summary.total = rs.getLong("total");
            summary.hospitalized = rs.getLong("hospitalized");
            summary.serious = rs.getLong("serious");
            summary.fatalities = rs.getLong("fatalities");
        }
        return summary;
    }

    // Queries grouped stats for road user, age, or gender from the Person table //
    private static List<GroupStats> queryGroupStats(Statement statement, String personWhere,
            String groupExpr, String groupAlias) throws Exception {
        List<GroupStats> stats = new ArrayList<>();
        String orderBy = switch (groupAlias) {
            case "age_group" -> ageOrderByClause();
            case "gender" -> "gender";
            default -> "total DESC";
        };
        String sql = "SELECT " + groupExpr + " AS " + groupAlias + ", "
                + "COUNT(*) AS total, "
                + "SUM(CASE WHEN p.TAKEN_HOSPITAL = 'Y' THEN 1 ELSE 0 END) AS hospitalized, "
                + "SUM(CASE WHEN p.INJ_LEVEL = 2 THEN 1 ELSE 0 END) AS serious, "
                + "SUM(CASE WHEN p.INJ_LEVEL = 1 THEN 1 ELSE 0 END) AS fatalities, "
                + "SUM(CASE WHEN p.INJ_LEVEL = 3 THEN 1 ELSE 0 END) AS other_inj, "
                + "SUM(CASE WHEN p.INJ_LEVEL = 4 THEN 1 ELSE 0 END) AS not_injured, "
                + "SUM(CASE WHEN p.SEX = 'M' THEN 1 ELSE 0 END) AS male, "
                + "SUM(CASE WHEN p.SEX = 'F' THEN 1 ELSE 0 END) AS female, "
                + "ROUND(AVG(" + ageMidpointExpr() + "), 1) AS avg_age "
                + "FROM Person p "
                + "LEFT JOIN Road_User ru ON p.ROAD_USER_TYPE = ru.ROAD_USER_TYPE "
                + personWhere
                + " GROUP BY 1"
                + " HAVING " + groupAlias + " IS NOT NULL AND " + groupAlias + " != 'Other'"
                + " ORDER BY " + orderBy;

        ResultSet rs = statement.executeQuery(sql);
        while (rs.next()) {
            stats.add(readGroupStats(rs, groupAlias));
        }
        return stats;
    }

    // Queries grouped stats from the date-filtered temp table //
    private static List<GroupStats> queryGroupStatsFiltered(Statement statement,
            String groupCol, String groupAlias) throws Exception {
        List<GroupStats> stats = new ArrayList<>();
        String orderBy = switch (groupAlias) {
            case "age_group" -> ageOrderByClause();
            case "gender" -> "gender";
            default -> "total DESC";
        };
        String sql = "SELECT " + groupCol + " AS " + groupAlias + ", "
                + "COUNT(*) AS total, "
                + "SUM(CASE WHEN taken_hospital = 'Y' THEN 1 ELSE 0 END) AS hospitalized, "
                + "SUM(CASE WHEN inj_level = 2 THEN 1 ELSE 0 END) AS serious, "
                + "SUM(CASE WHEN inj_level = 1 THEN 1 ELSE 0 END) AS fatalities, "
                + "SUM(CASE WHEN inj_level = 3 THEN 1 ELSE 0 END) AS other_inj, "
                + "SUM(CASE WHEN inj_level = 4 THEN 1 ELSE 0 END) AS not_injured, "
                + "SUM(CASE WHEN gender = 'Male' THEN 1 ELSE 0 END) AS male, "
                + "SUM(CASE WHEN gender = 'Female' THEN 1 ELSE 0 END) AS female, "
                + "ROUND(AVG(age_mid), 1) AS avg_age "
                + "FROM pa_filtered "
                + "GROUP BY " + groupCol
                + " HAVING " + groupAlias + " IS NOT NULL AND " + groupAlias + " != 'Other'"
                + " ORDER BY " + orderBy;

        ResultSet rs = statement.executeQuery(sql);
        while (rs.next()) {
            stats.add(readGroupStats(rs, groupAlias));
        }
        return stats;
    }

    // Maps one grouped-stats query row into a GroupStats object //
    private static GroupStats readGroupStats(ResultSet rs, String groupAlias) throws Exception {
        GroupStats row = new GroupStats();
        row.label = rs.getString(groupAlias);
        row.total = rs.getLong("total");
        row.hospitalized = rs.getLong("hospitalized");
        row.serious = rs.getLong("serious");
        row.fatalities = rs.getLong("fatalities");
        row.otherInjured = rs.getLong("other_inj");
        row.notInjured = rs.getLong("not_injured");
        row.male = rs.getLong("male");
        row.female = rs.getLong("female");
        row.avgAge = rs.getObject("avg_age") == null ? 0 : rs.getDouble("avg_age");
        return row;
    }

    // Builds injury-mix chart rows from road-user grouped stats //
    private static List<InjuryMixRow> injuryMixFromGroupStats(List<GroupStats> roadUserStats) {
        List<InjuryMixRow> rows = new ArrayList<>();
        for (GroupStats stat : roadUserStats) {
            if ("Not Stated".equals(stat.label) || stat.total <= 0) {
                continue;
            }
            InjuryMixRow row = new InjuryMixRow();
            row.label = stat.label;
            row.total = stat.total;
            row.fatalities = stat.fatalities;
            row.serious = stat.serious;
            row.other = stat.otherInjured;
            row.notInjured = stat.notInjured;
            rows.add(row);
        }
        return rows;
    }

    // Builds derived risk comparison table rows from road-user stats //
    private static List<RiskRow> buildRiskRows(List<GroupStats> roadUserStats, CohortSummary summary) {
        List<RiskRow> rows = new ArrayList<>();
        for (GroupStats stat : roadUserStats) {
            if ("Not Stated".equals(stat.label)) {
                continue;
            }
            RiskRow row = new RiskRow();
            row.roadUserType = stat.label;
            row.total = stat.total;
            row.hospPct = stat.hospRate();
            row.hospVsAvg = round1(row.hospPct - summary.hospRate());
            row.fatalPct = stat.fatalRate();
            row.fatalVsAvg = round1(row.fatalPct - summary.fatalRate());
            row.male = stat.male;
            row.female = stat.female;
            row.avgAge = stat.avgAge;
            rows.add(row);
        }
        return rows;
    }

    // Selects road user types above cohort average for hospitalisation or fatality //
    private static List<OutlierRow> buildOutlierRows(List<GroupStats> roadUserStats, CohortSummary summary) {
        return roadUserStats.stream()
                .filter(s -> !"Not Stated".equals(s.label))
                .filter(s -> s.hospRate() > summary.hospRate() || s.fatalRate() > summary.fatalRate())
                .sorted(Comparator.comparingDouble((GroupStats s) -> Math.max(
                        s.hospRate() - summary.hospRate(),
                        s.fatalRate() - summary.fatalRate())).reversed())
                .map(s -> new OutlierRow(
                        s.label,
                        s.hospRate(), summary.hospRate(),
                        s.fatalRate(), summary.fatalRate()))
                .limit(5)
                .toList();
    }

    // Builds the above-average serious injury chart, adapting breakdown to active filters //
    private static SeriousInjuryChart buildSeriousInjuryChart(String age, String roadUser,
            List<GroupStats> roadUserStats, List<GroupStats> ageStats,
            List<GroupStats> genderStats, CohortSummary summary) {
        SeriousInjuryChart chart = new SeriousInjuryChart();
        chart.benchmark = summary.seriousRate();
        chart.scaleMax = 60;

        if (!"all".equals(age) && !"all".equals(roadUser)) {
            chart.title = "Above-Average Serious Injury by Gender";
            chart.subtitle = "Within your selected age and road user filters";
            chart.bars = aboveAverageBars(genderStats, chart.benchmark, 6, GroupStats::seriousRate);
        } else if (!"all".equals(age)) {
            chart.title = "Above-Average Serious Injury by Road User Type";
            chart.subtitle = "Within your selected age group";
            chart.bars = aboveAverageBars(roadUserStats, chart.benchmark, 6, GroupStats::seriousRate);
        } else if (!"all".equals(roadUser)) {
            chart.title = "Above-Average Serious Injury by Age";
            chart.subtitle = "Within your selected road user type";
            chart.bars = aboveAverageBars(ageStats, chart.benchmark, 6, GroupStats::seriousRate);
        } else {
            chart.title = "Above-Average Serious Injury by Age";
            chart.subtitle = null;
            chart.bars = aboveAverageBars(ageStats, chart.benchmark, 6, GroupStats::seriousRate);
        }
        return chart;
    }

    // Builds the above-average hospitalisation chart, adapting breakdown to active filters //
    private static SeriousInjuryChart buildHospRateChart(String age, String roadUser,
            List<GroupStats> roadUserStats, List<GroupStats> ageStats,
            List<GroupStats> genderStats, CohortSummary summary) {
        SeriousInjuryChart chart = new SeriousInjuryChart();
        chart.benchmark = summary.hospRate();
        chart.scaleMax = 60;

        if (!"all".equals(age) && !"all".equals(roadUser)) {
            chart.title = "Above-Average Hospitalisation by Gender";
            chart.subtitle = "Within your selected age and road user filters";
            chart.bars = aboveAverageBars(genderStats, chart.benchmark, 6, GroupStats::hospRate);
        } else if (!"all".equals(age)) {
            chart.title = "Above-Average Hospitalisation by Road User Type";
            chart.subtitle = "Within your selected age group";
            chart.bars = aboveAverageBars(roadUserStats, chart.benchmark, 6, GroupStats::hospRate);
        } else if (!"all".equals(roadUser)) {
            chart.title = "Above-Average Hospitalisation by Age";
            chart.subtitle = "Within your selected road user type";
            chart.bars = aboveAverageBars(ageStats, chart.benchmark, 6, GroupStats::hospRate);
        } else {
            chart.title = "Above-Average Hospitalisation by Age";
            chart.subtitle = null;
            chart.bars = aboveAverageBars(ageStats, chart.benchmark, 6, GroupStats::hospRate);
        }
        return chart;
    }

    // Queries yearly people counts joined to Accident dates //
    private static List<TrendPoint> queryTrend(Statement statement, String personWhere) throws Exception {
        List<TrendPoint> points = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT strftime('%Y', a.ACCIDENT_DATE) AS period, COUNT(*) AS cnt "
                + "FROM Person p "
                + "JOIN Accident a ON p.ACCIDENT_NO = a.ACCIDENT_NO ");
        if (personWhere.isEmpty()) {
            sql.append("WHERE a.ACCIDENT_DATE IS NOT NULL");
        } else {
            sql.append(personWhere).append(" AND a.ACCIDENT_DATE IS NOT NULL");
        }
        sql.append(" GROUP BY period ORDER BY period");
        ResultSet rs = statement.executeQuery(sql.toString());
        while (rs.next()) {
            String period = rs.getString("period");
            if (period != null && !period.isBlank()) {
                TrendPoint point = new TrendPoint();
                point.period = period;
                point.count = rs.getLong("cnt");
                points.add(point);
            }
        }
        return points;
    }

    // Queries yearly counts from the date-filtered temp table //
    private static List<TrendPoint> queryTrendFiltered(Statement statement) throws Exception {
        List<TrendPoint> points = new ArrayList<>();
        String sql = """
            SELECT acc_year AS period, COUNT(*) AS cnt
            FROM pa_filtered
            WHERE acc_year IS NOT NULL
            GROUP BY acc_year
            ORDER BY acc_year""";
        ResultSet rs = statement.executeQuery(sql);
        while (rs.next()) {
            TrendPoint point = new TrendPoint();
            point.period = rs.getString("period");
            point.count = rs.getLong("cnt");
            points.add(point);
        }
        return points;
    }

    // Returns the top groups whose rate exceeds the cohort benchmark //
    private static List<CompareBar> aboveAverageBars(List<GroupStats> stats, double benchmark, int limit,
            java.util.function.ToDoubleFunction<GroupStats> rateFn) {
        return stats.stream()
                .filter(s -> !"Not Stated".equals(s.label))
                .filter(s -> rateFn.applyAsDouble(s) > benchmark)
                .sorted(Comparator.comparingDouble(rateFn).reversed())
                .limit(limit)
                .map(s -> bar(s.label, rateFn.applyAsDouble(s), benchmark))
                .toList();
    }

    // Creates one compare-bar entry for grouped vertical bar charts //
    private static CompareBar bar(String label, double rate, double benchmark) {
        CompareBar b = new CompareBar();
        b.label = label;
        b.rate = round1(rate);
        b.benchmark = round1(benchmark);
        return b;
    }

    // Rounds a percentage to one decimal place //
    private static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    // Builds SQL filter conditions for age, road user, injury, and hospital //
    private static List<String> personConditions(String age, String roadUser, String injury, String hospital) {
        List<String> conditions = new ArrayList<>();
        if (!"all".equals(age)) {
            conditions.add(ageBucketCondition(age));
        }
        if (!"all".equals(roadUser)) {
            conditions.add(roadUserCondition(roadUser));
        }
        if (!"all".equals(injury)) {
            conditions.add(injuryCondition(injury));
        }
        if ("yes".equals(hospital)) {
            conditions.add("p.TAKEN_HOSPITAL = 'Y'");
        } else if ("no".equals(hospital)) {
            conditions.add("p.TAKEN_HOSPITAL = 'N'");
        }
        return conditions;
    }

    // Joins SQL conditions into a WHERE clause, or returns empty when none apply //
    private static String whereClause(List<String> conditions) {
        if (conditions.isEmpty()) {
            return "";
        }
        return " WHERE " + String.join(" AND ", conditions);
    }

    // Returns an empty AnalysisData shell for invalid dates or no matching rows //
    private static AnalysisData createEmptyAnalysisData(boolean invalidDateRange) {
        AnalysisData data = new AnalysisData();
        data.invalidDateRange = invalidDateRange;
        data.riskRows = List.of();
        data.elevatedRoadUsers = List.of();
        SeriousInjuryChart chart = new SeriousInjuryChart();
        chart.title = "Above-Average Serious Injury by Age";
        chart.bars = List.of();
        chart.benchmark = 0;
        chart.scaleMax = 60;
        data.seriousInjuryChart = chart;
        SeriousInjuryChart hospChart = new SeriousInjuryChart();
        hospChart.title = "Above-Average Hospitalisation by Age";
        hospChart.bars = List.of();
        hospChart.benchmark = 0;
        hospChart.scaleMax = 60;
        data.hospRateChart = hospChart;
        data.injuryMix = List.of();
        data.trendPoints = List.of();
        data.summary = new CohortSummary();
        return data;
    }

    // Returns true when a date input field contains non-blank text //
    private static boolean hasDateInput(String value) {
        return value != null && !value.isBlank();
    }

    // Returns true when submitted dates are invalid or out of order //
    private static boolean isInvalidDateSubmission(String rawFrom, String rawTo,
            String parsedFrom, String parsedTo) {
        if (hasDateInput(rawFrom) && parsedFrom == null) {
            return true;
        }
        if (hasDateInput(rawTo) && parsedTo == null) {
            return true;
        }
        return parsedFrom != null && parsedTo != null && parsedFrom.compareTo(parsedTo) > 0;
    }

    // Builds the user-facing error message for an invalid date range //
    private static String dateRangeErrorMessage(String rawFrom, String rawTo,
            String parsedFrom, String parsedTo) {
        if (hasDateInput(rawFrom) && parsedFrom == null) {
            return "Start date is invalid. Use DD/MM/YYYY with a valid day and month.";
        }
        if (hasDateInput(rawTo) && parsedTo == null) {
            return "End date is invalid. Use DD/MM/YYYY with a valid day and month.";
        }
        if (parsedFrom != null && parsedTo != null && parsedFrom.compareTo(parsedTo) > 0) {
            return "Start date must be on or before the end date.";
        }
        return "Invalid date range. Use DD/MM/YYYY with a valid day and month.";
    }

    // Parses and validates a date submitted as DD/MM/YYYY into ISO yyyy-MM-dd //
    private static String sanitiseDate(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        int day;
        int month;
        int year;
        String digits = value.replaceAll("\\D", "");
        if (digits.length() == 8) {
            day = Integer.parseInt(digits.substring(0, 2));
            month = Integer.parseInt(digits.substring(2, 4));
            year = Integer.parseInt(digits.substring(4, 8));
        } else {
            String clean = value.trim().replaceAll("[^0-9-/]", "").replace('/', '-');
            if (clean.matches("\\d{2}-\\d{2}-\\d{4}")) {
                String[] parts = clean.split("-");
                day = Integer.parseInt(parts[0]);
                month = Integer.parseInt(parts[1]);
                year = Integer.parseInt(parts[2]);
            } else if (clean.matches("\\d{4}-\\d{2}-\\d{2}")) {
                String[] parts = clean.split("-");
                year = Integer.parseInt(parts[0]);
                month = Integer.parseInt(parts[1]);
                day = Integer.parseInt(parts[2]);
            } else {
                return null;
            }
        }
        try {
            return LocalDate.of(year, month, day).toString();
        } catch (DateTimeException ex) {
            return null;
        }
    }

    // Formats an ISO date as DD/MM/YYYY for display in the filter form //
    private static String formatDateDisplay(String isoDate) {
        if (isoDate == null || !isoDate.matches("\\d{4}-\\d{2}-\\d{2}")) {
            return isoDate;
        }
        String[] parts = isoDate.split("-");
        return parts[2] + "/" + parts[1] + "/" + parts[0];
    }

    // Builds a caption describing the active date range filter, if any //
    private static String dateFilterCaption(String dateFrom, String dateTo) {
        if (dateFrom == null && dateTo == null) {
            return null;
        }
        if (dateFrom != null && dateTo != null) {
            return "Showing data from " + formatDateDisplay(dateFrom)
                    + " to " + formatDateDisplay(dateTo);
        }
        if (dateFrom != null) {
            return "Showing data from " + formatDateDisplay(dateFrom);
        }
        return "Showing data up to " + formatDateDisplay(dateTo);
    }

    // Maps a filter age bucket to its SQL condition //
    private static String ageBucketCondition(String age) {
        return switch (age) {
            case "26-35" -> AGE_BUCKET_SQL[1];
            case "36-45" -> AGE_BUCKET_SQL[2];
            case "46-55" -> AGE_BUCKET_SQL[3];
            case "56-65" -> AGE_BUCKET_SQL[4];
            case "66+" -> AGE_BUCKET_SQL[5];
            default -> AGE_BUCKET_SQL[0];
        };
    }

    // Maps a filter road-user value to its SQL condition //
    private static String roadUserCondition(String roadUser) {
        return switch (roadUser) {
            case "passenger" -> "p.ROAD_USER_TYPE IN (SELECT ROAD_USER_TYPE FROM Road_User "
                    + "WHERE ROAD_USER_TYPE_DESC IN ('Passengers', 'Pillion Passengers'))";
            case "pedestrian" -> "p.ROAD_USER_TYPE IN (SELECT ROAD_USER_TYPE FROM Road_User "
                    + "WHERE ROAD_USER_TYPE_DESC = 'Pedestrians')";
            case "cyclist" -> "p.ROAD_USER_TYPE IN (SELECT ROAD_USER_TYPE FROM Road_User "
                    + "WHERE ROAD_USER_TYPE_DESC = 'Bicyclists')";
            case "motorcyclist" -> "p.ROAD_USER_TYPE IN (SELECT ROAD_USER_TYPE FROM Road_User "
                    + "WHERE ROAD_USER_TYPE_DESC = 'Motorcyclists')";
            default -> "p.ROAD_USER_TYPE IN (SELECT ROAD_USER_TYPE FROM Road_User "
                    + "WHERE ROAD_USER_TYPE_DESC = 'Drivers')";
        };
    }

    // Maps a filter injury value to its SQL condition //
    private static String injuryCondition(String injury) {
        return switch (injury) {
            case "fatality" -> "p.INJ_LEVEL = 1";
            case "serious" -> "p.INJ_LEVEL = 2";
            case "other" -> "p.INJ_LEVEL = 3";
            default -> "p.INJ_LEVEL = 4";
        };
    }

    // SQL CASE expression that normalises road user type labels //
    private static String roadUserExpr() {
        return """
            CASE ru.ROAD_USER_TYPE_DESC
                WHEN 'Drivers' THEN 'Driver'
                WHEN 'Passengers' THEN 'Passenger'
                WHEN 'Pedestrians' THEN 'Pedestrian'
                WHEN 'Bicyclists' THEN 'Cyclist'
                WHEN 'Motorcyclists' THEN 'Motorcyclist'
                ELSE COALESCE(ru.ROAD_USER_TYPE_DESC, 'Not Stated')
            END""";
    }

    // SQL CASE expression that normalises gender labels //
    private static String genderExpr() {
        return """
            CASE p.SEX
                WHEN 'M' THEN 'Male'
                WHEN 'F' THEN 'Female'
                ELSE 'Not Stated'
            END""";
    }

    // SQL CASE expression that buckets raw age groups into dashboard labels //
    private static String ageGroupExpr() {
        return "CASE WHEN " + AGE_BUCKET_SQL[0] + " THEN '18-25'"
                + " WHEN " + AGE_BUCKET_SQL[1] + " THEN '26-35'"
                + " WHEN " + AGE_BUCKET_SQL[2] + " THEN '36-45'"
                + " WHEN " + AGE_BUCKET_SQL[3] + " THEN '46-55'"
                + " WHEN " + AGE_BUCKET_SQL[4] + " THEN '56-65'"
                + " WHEN " + AGE_BUCKET_SQL[5] + " THEN '66+'"
                + " ELSE 'Other' END";
    }

    // SQL ORDER BY clause that sorts age group labels in logical order //
    private static String ageOrderByClause() {
        return "CASE age_group "
                + "WHEN '18-25' THEN 1 WHEN '26-35' THEN 2 WHEN '36-45' THEN 3 "
                + "WHEN '46-55' THEN 4 WHEN '56-65' THEN 5 WHEN '66+' THEN 6 ELSE 7 END";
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

    // Builds the advanced filter form with dropdowns and date range inputs //
    private static String buildFilterForm(String age, String roadUser, String injury, String hospital,
            String dateFrom, String dateTo, String dateError) {
        String fromValue = dateFrom != null ? escapeHtml(dateFrom) : "";
        String toValue = dateTo != null ? escapeHtml(dateTo) : "";
        return """
            <form id='pa-filter-form' class='filter-bar filter-bar--lavender' method='get' action='/peopleanalysis'>
                <h3>Advanced Filter</h3>
                <div class='filter-grid pa-filter-grid'>
                    <div class='filter-group'>
                        <label for='pa-age'>Age Group</label>
                        <select id='pa-age' name='age' onchange='this.form.submit()'>
            """
                + option("all", age, "All Ages")
                + option("18-25", age, "18-25")
                + option("26-35", age, "26-35")
                + option("36-45", age, "36-45")
                + option("46-55", age, "46-55")
                + option("56-65", age, "56-65")
                + option("66+", age, "66+")
                + """
                        </select>
                    </div>
                    <div class='filter-group'>
                        <label for='pa-roadUser'>Road User Type</label>
                        <select id='pa-roadUser' name='roadUser' onchange='this.form.submit()'>
            """
                + option("all", roadUser, "All Users")
                + option("driver", roadUser, "Driver")
                + option("passenger", roadUser, "Passenger")
                + option("pedestrian", roadUser, "Pedestrian")
                + option("cyclist", roadUser, "Cyclist")
                + option("motorcyclist", roadUser, "Motorcyclist")
                + """
                        </select>
                    </div>
                    <div class='filter-group'>
                        <label for='pa-injury'>Injury Severity</label>
                        <select id='pa-injury' name='injury' onchange='this.form.submit()'>
            """
                + option("all", injury, "All Types")
                + option("fatality", injury, "Fatality")
                + option("serious", injury, "Serious Injury")
                + option("other", injury, "Other Injury")
                + option("not_injured", injury, "Not Injured")
                + """
                        </select>
                    </div>
                    <div class='filter-group'>
                        <label for='pa-hospital'>Hospitalization</label>
                        <select id='pa-hospital' name='hospital' onchange='this.form.submit()'>
            """
                + option("all", hospital, "All Cases")
                + option("yes", hospital, "Hospitalized")
                + option("no", hospital, "Not Hospitalized")
                + """
                        </select>
                    </div>
                    <div class='filter-group pa-date-range'>
                        <label for='pa-dateFrom'>Date Range</label>
                        <div class='pa-date-range-row'>
                            <input type='text' id='pa-dateFrom' name='dateFrom' class='pa-date-input' placeholder='DD/MM/YYYY' inputmode='numeric' maxlength='10' autocomplete='off'"""
                + dateInputValue(fromValue)
                + """
                            >
                            <span class='pa-date-range-sep'>To</span>
                            <input type='text' id='pa-dateTo' name='dateTo' class='pa-date-input' placeholder='DD/MM/YYYY' inputmode='numeric' maxlength='10' autocomplete='off'"""
                + dateInputValue(toValue)
                + """
                            >
                        </div>"""
                + (dateError != null
                        ? "<p class='pa-date-error'>" + escapeHtml(dateError) + "</p>"
                        : "")
                + """
                    </div>
                </div>
                <div class='btn-row'>
                    <button type='submit' class='btn btn-primary'>Apply Filters</button>
                    <a href='/peopleanalysis' class='btn btn-outline'>Reset</a>
                </div>
            </form>
            """;
    }

    // Builds the value attribute for a date input when a date is present //
    private static String dateInputValue(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        return " value='" + value + "'";
    }

    // Builds the derived risk comparison table card //
    private static String buildRiskTableCard(List<RiskRow> rows, String dateFrom, String dateTo) {
        StringBuilder html = new StringBuilder();
        html.append("<div class='card pa-risk-card'>");
        html.append("<h2>Derived Risk Comparison</h2>");
        String caption = dateFilterCaption(dateFrom, dateTo);
        if (caption != null) {
            html.append("<p class='pa-chart-subtitle'>").append(escapeHtml(caption)).append("</p>");
        }
        if (rows.isEmpty()) {
            html.append("<p class='db-placeholder'>No data available for the selected filters.</p>");
            html.append("</div>");
            return html.toString();
        }
        html.append("""
            <div class='table-wrap pa-risk-table-wrap'>
                <table>
                    <thead>
                        <tr>
                            <th>Road User Type</th>
                            <th>Total</th>
                            <th>Hospitalized %</th>
                            <th>Hospitalized vs Avg.</th>
                            <th>Fatal %</th>
                            <th>Fatal vs Avg.</th>
                            <th>Male</th>
                            <th>Female</th>
                            <th>Avg. Age</th>
                        </tr>
                    </thead>
                    <tbody>
            """);
        for (RiskRow row : rows) {
            html.append("<tr>");
            html.append("<td class='pa-road-user'>").append(escapeHtml(row.roadUserType)).append("</td>");
            html.append("<td>").append(formatCount(row.total)).append("</td>");
            html.append("<td>").append(fmtPct(row.hospPct)).append("</td>");
            html.append("<td>").append(vsAvgCell(row.hospVsAvg)).append("</td>");
            html.append("<td>").append(fmtPct(row.fatalPct)).append("</td>");
            html.append("<td>").append(vsAvgCell(row.fatalVsAvg)).append("</td>");
            html.append("<td>").append(formatCount(row.male)).append("</td>");
            html.append("<td>").append(formatCount(row.female)).append("</td>");
            html.append("<td>").append(String.format("%.1f", row.avgAge)).append("</td>");
            html.append("</tr>");
        }
        html.append("</tbody></table></div></div>");
        return html.toString();
    }

    // Assembles the two-row discovery and comparison chart grid //
    private static String buildChartsGrid(AnalysisData data) {
        StringBuilder html = new StringBuilder();
        html.append("<div class='pa-charts-grid'>");

        html.append("<div class='pa-charts-row pa-charts-row--wide'>");
        html.append(chartCard(
                "Elevated Risk Road User Types",
                "Top 5 groups above cohort average for hospitalisation or fatality",
                "Group Rate (%)",
                "Cohort Average (%)",
                buildOutlierChart(data.elevatedRoadUsers)));
        html.append(chartCard(
                "Injury Severity Mix by Road User Type",
                null,
                null,
                null,
                buildInjuryMixChart(data.injuryMix),
                "pa-chart-card--mix"));
        html.append("</div>");

        html.append("<div class='pa-charts-row pa-charts-row--compare'>");
        html.append(chartCard(
                data.seriousInjuryChart.title,
                data.seriousInjuryChart.subtitle,
                "Serious Injury Rate (%)",
                "Cohort Average (%)",
                buildGroupedVBarChart(data.seriousInjuryChart.bars, data.seriousInjuryChart.scaleMax),
                "pa-chart-card--vbar"));
        html.append(chartCard(
                data.hospRateChart.title,
                data.hospRateChart.subtitle,
                "Hospitalisation Rate (%)",
                "Cohort Average (%)",
                buildGroupedVBarChart(data.hospRateChart.bars, data.hospRateChart.scaleMax),
                "pa-chart-card--vbar"));
        html.append("</div>");

        html.append("</div>");
        return html.toString();
    }

    // Builds the full-width people-involved-over-time trend chart card //
    private static String buildTrendChartCard(List<TrendPoint> points, String dateFrom, String dateTo) {
        StringBuilder html = new StringBuilder();
        html.append("<div class='card pa-trend-card'>");
        html.append("<h2>People Involved Over Time</h2>");
        String caption = dateFilterCaption(dateFrom, dateTo);
        html.append("<p class='pa-trend-subtitle'>");
        if (caption != null) {
            html.append(escapeHtml(caption));
        } else {
            html.append("Yearly count of people in the filtered cohort");
        }
        html.append("</p>");
        html.append(buildTrendChart(points));
        html.append("</div>");
        return html.toString();
    }

    // Builds one chart card wrapper with optional subtitle and legend //
    private static String chartCard(String title, String subtitle, String darkLegend,
            String lightLegend, String chartHtml) {
        return chartCard(title, subtitle, darkLegend, lightLegend, chartHtml, null);
    }

    // Builds one chart card wrapper with an optional extra CSS class //
    private static String chartCard(String title, String subtitle, String darkLegend,
            String lightLegend, String chartHtml, String extraClass) {
        StringBuilder html = new StringBuilder();
        html.append("<div class='card pa-chart-card");
        if (extraClass != null && !extraClass.isBlank()) {
            html.append(" ").append(extraClass);
        }
        html.append("'>");
        html.append("<h2>").append(escapeHtml(title)).append("</h2>");
        if (subtitle != null && !subtitle.isBlank()) {
            html.append("<p class='pa-chart-subtitle'>").append(escapeHtml(subtitle)).append("</p>");
        }
        if (darkLegend != null && lightLegend != null) {
            html.append("<div class='pa-chart-legend'>");
            html.append("<span><i class='pa-swatch pa-swatch--dark'></i>").append(escapeHtml(darkLegend)).append("</span>");
            html.append("<span><i class='pa-swatch pa-swatch--light'></i>").append(escapeHtml(lightLegend)).append("</span>");
            html.append("</div>");
        }
        html.append(chartHtml);
        html.append("</div>");
        return html.toString();
    }

    // Builds the dynamic Key Insights accordion from the loaded analysis data //
    private static String buildInsightsSection(AnalysisData data, String age, String roadUser,
            String injury, String hospital) {
        StringBuilder html = new StringBuilder();
        html.append("""
            <section class='pa-insights'>
                <h2>Key Insights &amp; Observations</h2>
                <div class='acc-list'>
            """);

        if (data == null) {
            html.append(insightItem("Insights unavailable",
                    "Could not load analysis data. Insights will appear once the database connection is restored.",
                    true));
        } else if (data.invalidDateRange) {
            html.append(insightItem("Invalid date range",
                    "Correct the date range filter to generate insights for your selected cohort.", true));
        } else if (data.summary.total == 0) {
            html.append(insightItem("No matching records",
                    "No people match the current filters. Broaden or reset your filters to see insights.", true));
        } else {
            html.append(insightItem("High Risk Road Users", elevatedRiskInsight(data.elevatedRoadUsers), true));
            html.append(insightItem("Serious Injury Patterns", seriousInjuryInsight(data.seriousInjuryChart), false));
            html.append(insightItem("Severity Mix", severityMixInsight(data.injuryMix), false));
            html.append(insightItem("Hospitalisation Patterns", hospitalisationInsight(data.hospRateChart), false));
            html.append(insightItem("Temporal Trends", trendInsight(data.trendPoints, data.dateFrom, data.dateTo),
                    false));
            html.append(insightItem("Cohort Summary",
                    cohortSummaryInsight(data.summary, age, roadUser, injury, hospital,
                            data.dateFrom, data.dateTo),
                    false));
            html.append(insightItem("Comparative Insights", comparativeInsight(data.riskRows), false));
        }

        html.append("""
                </div>
            </section>
            """);
        return html.toString();
    }

    // Builds one accordion item for the insights section //
    private static String insightItem(String title, String body, boolean open) {
        String state = open ? " open" : "";
        return "<div class='acc-item'>"
                + "<button class='acc-trigger" + state + "' type='button'>"
                + escapeHtml(title) + "</button>"
                + "<div class='acc-body" + state + "'><p>" + escapeHtml(body) + "</p></div>"
                + "</div>";
    }

    // Generates insight text for elevated-risk road user types //
    private static String elevatedRiskInsight(List<OutlierRow> rows) {
        if (rows.isEmpty()) {
            return "No road user types in this cohort exceed the cohort average for hospitalisation or fatality.";
        }
        List<String> names = rows.stream().map(r -> r.label).limit(3).toList();
        OutlierRow top = rows.get(0);
        return naturalList(names) + " exceed the cohort average in your current filters. "
                + top.label + " shows the widest gap, with "
                + fmtPct(top.hospRate) + " hospitalised (avg " + fmtPct(top.hospBenchmark) + ") and "
                + fmtPct(top.fatalRate) + " fatality (avg " + fmtPct(top.fatalBenchmark) + ").";
    }

    // Generates insight text for the above-average serious injury chart //
    private static String seriousInjuryInsight(SeriousInjuryChart chart) {
        if (chart.bars.isEmpty()) {
            return "No groups in this cohort exceed the " + fmtPct(chart.benchmark)
                    + " serious injury average for the current breakdown.";
        }
        CompareBar top = chart.bars.get(0);
        return chart.title + " highlights " + top.label + " at " + fmtPct(top.rate)
                + " serious injury, compared with the cohort average of " + fmtPct(top.benchmark) + "."
                + (chart.subtitle != null ? " " + chart.subtitle + "." : "");
    }

    // Generates insight text for the injury severity mix chart //
    private static String severityMixInsight(List<InjuryMixRow> rows) {
        if (rows.isEmpty()) {
            return "No injury severity mix is available for the selected filters.";
        }
        InjuryMixRow top = rows.stream()
                .max(Comparator.comparingDouble(r -> r.fatalityPct() + r.seriousPct()))
                .orElse(rows.get(0));
        double severeShare = round1(top.fatalityPct() + top.seriousPct());
        return top.label + " has the highest combined fatality and serious injury share at "
                + fmtPct(severeShare) + " of people in this cohort (fatality "
                + fmtPct(top.fatalityPct()) + ", serious " + fmtPct(top.seriousPct()) + ").";
    }

    // Generates insight text for the above-average hospitalisation chart //
    private static String hospitalisationInsight(SeriousInjuryChart chart) {
        if (chart.bars.isEmpty()) {
            return "No groups exceed the " + fmtPct(chart.benchmark)
                    + " hospitalisation average for the current breakdown.";
        }
        CompareBar top = chart.bars.get(0);
        return chart.title + " shows " + top.label + " at " + fmtPct(top.rate)
                + " hospitalised, " + String.format("%+.1f%%", round1(top.rate - top.benchmark))
                + " above the cohort average of " + fmtPct(top.benchmark) + ".";
    }

    // Generates insight text describing the trend over time //
    private static String trendInsight(List<TrendPoint> points, String dateFrom, String dateTo) {
        if (points.isEmpty()) {
            if (dateFrom != null || dateTo != null) {
                return "No yearly trend data is available within the selected date range.";
            }
            return "No yearly trend data is available for the current filters.";
        }
        if (points.size() == 1) {
            TrendPoint only = points.get(0);
            return "Only " + only.period + " appears in the filtered data, with "
                    + formatCount(only.count) + " people involved.";
        }
        TrendPoint first = points.get(0);
        TrendPoint last = points.get(points.size() - 1);
        double change = first.count > 0
                ? round1((last.count - first.count) * 100.0 / first.count) : 0;
        String direction = last.count > first.count ? "rising"
                : last.count < first.count ? "falling" : "stable";
        return "People involved moved from " + formatCount(first.count) + " in " + first.period
                + " to " + formatCount(last.count) + " in " + last.period + " — a "
                + direction + " trend (" + String.format("%+.1f%%", change) + " change).";
    }

    // Generates insight text summarising cohort size, rates, and active filters //
    private static String cohortSummaryInsight(CohortSummary summary, String age, String roadUser,
            String injury, String hospital, String dateFrom, String dateTo) {
        String filters = describeActiveFilters(age, roadUser, injury, hospital, dateFrom, dateTo);
        return "This cohort contains " + formatCount(summary.total) + " people with "
                + fmtPct(summary.hospRate()) + " hospitalised, "
                + fmtPct(summary.seriousRate()) + " seriously injured, and "
                + fmtPct(summary.fatalRate()) + " fatalities. " + filters;
    }

    // Generates insight text from the derived risk comparison table //
    private static String comparativeInsight(List<RiskRow> rows) {
        if (rows.isEmpty()) {
            return "No comparative risk rows are available for the selected filters.";
        }
        RiskRow topHosp = rows.stream()
                .max(Comparator.comparingDouble(r -> r.hospVsAvg))
                .orElse(rows.get(0));
        RiskRow topFatal = rows.stream()
                .max(Comparator.comparingDouble(r -> r.fatalVsAvg))
                .orElse(rows.get(0));
        if (topHosp.roadUserType.equals(topFatal.roadUserType)) {
            return topHosp.roadUserType + " leads on both measures in the risk table: hospitalisation "
                    + fmtPct(topHosp.hospPct) + " (" + String.format("%+.1f%%", topHosp.hospVsAvg)
                    + " vs avg) and fatality " + fmtPct(topFatal.fatalPct) + " ("
                    + String.format("%+.1f%%", topFatal.fatalVsAvg) + " vs avg).";
        }
        return topHosp.roadUserType + " has the highest hospitalisation gap ("
                + String.format("%+.1f%%", topHosp.hospVsAvg) + " vs avg), while "
                + topFatal.roadUserType + " has the highest fatality gap ("
                + String.format("%+.1f%%", topFatal.fatalVsAvg) + " vs avg).";
    }

    // Describes which filters are currently narrowing the cohort //
    private static String describeActiveFilters(String age, String roadUser, String injury,
            String hospital, String dateFrom, String dateTo) {
        List<String> parts = new ArrayList<>();
        if (!"all".equals(age)) {
            parts.add("age " + age);
        }
        if (!"all".equals(roadUser)) {
            parts.add(filterRoadUserLabel(roadUser));
        }
        if (!"all".equals(injury)) {
            parts.add(filterInjuryLabel(injury));
        }
        if ("yes".equals(hospital)) {
            parts.add("hospitalised only");
        } else if ("no".equals(hospital)) {
            parts.add("not hospitalised only");
        }
        String dateCaption = dateFilterCaption(dateFrom, dateTo);
        if (dateCaption != null) {
            parts.add(dateCaption.toLowerCase());
        }
        if (parts.isEmpty()) {
            return "No filters are currently applied.";
        }
        return "Filters applied: " + String.join("; ", parts) + ".";
    }

    // Returns a readable label for a road-user filter value //
    private static String filterRoadUserLabel(String roadUser) {
        return switch (roadUser) {
            case "driver" -> "drivers";
            case "passenger" -> "passengers";
            case "pedestrian" -> "pedestrians";
            case "cyclist" -> "cyclists";
            case "motorcyclist" -> "motorcyclists";
            default -> roadUser;
        };
    }

    // Returns a readable label for an injury filter value //
    private static String filterInjuryLabel(String injury) {
        return switch (injury) {
            case "fatality" -> "fatalities only";
            case "serious" -> "serious injuries only";
            case "other" -> "other injuries only";
            case "not_injured" -> "not injured only";
            default -> injury;
        };
    }

    // Joins a short list of labels with commas and "and" //
    private static String naturalList(List<String> items) {
        if (items.isEmpty()) {
            return "";
        }
        if (items.size() == 1) {
            return items.get(0);
        }
        if (items.size() == 2) {
            return items.get(0) + " and " + items.get(1);
        }
        return String.join(", ", items.subList(0, items.size() - 1)) + ", and " + items.get(items.size() - 1);
    }

    // Builds the elevated-risk horizontal bar chart HTML //
    private static String buildOutlierChart(List<OutlierRow> rows) {
        if (rows.isEmpty()) {
            return "<p class='db-placeholder'>No road user types exceed the cohort average for hospitalisation or fatality.</p>";
        }
        StringBuilder html = new StringBuilder();
        html.append("<div class='pa-outlier-chart'>");
        for (OutlierRow row : rows) {
            html.append("<div class='pa-outlier-group'>");
            html.append("<span class='pa-outlier-label'>").append(escapeHtml(row.label)).append("</span>");
            html.append("<div class='pa-outlier-metrics'>");
            html.append(outlierMetricRow("Hospitalised", row.hospRate, row.hospBenchmark, 100));
            html.append(outlierMetricRow("Fatality", row.fatalRate, row.fatalBenchmark, 10));
            html.append("</div></div>");
        }
        html.append("</div>");
        return html.toString();
    }

    // Builds one hospitalised/fatality metric row in the elevated-risk chart //
    private static String outlierMetricRow(String metric, double rate, double benchmark, int scaleMax) {
        int rateW = barWidthPct(rate, scaleMax);
        int benchW = barWidthPct(benchmark, scaleMax);
        return "<div class='pa-outlier-metric'>"
                + "<span class='pa-outlier-metric-label'>" + escapeHtml(metric) + "</span>"
                + "<div class='pa-outlier-bars'>"
                + hbarRow(rateW, DARK_BAR, metric + " rate", fmtPct(rate))
                + hbarRow(benchW, LIGHT_BAR, "Cohort avg", fmtPct(benchmark))
                + "</div></div>";
    }

    // Builds the 100% stacked injury severity mix chart HTML //
    private static String buildInjuryMixChart(List<InjuryMixRow> rows) {
        if (rows.isEmpty()) {
            return "<p class='db-placeholder'>No injury mix data available for the selected filters.</p>";
        }
        StringBuilder html = new StringBuilder();
        html.append("<div class='pa-mix-wrap'>");
        html.append("<div class='pa-mix-legend'>");
        html.append(mixLegendItem(DARK_BAR, "Fatality"));
        html.append(mixLegendItem(COLOR_SERIOUS, "Serious"));
        html.append(mixLegendItem(COLOR_OTHER, "Other Injury"));
        html.append(mixLegendItem(COLOR_NOT_INJURED, "Not Injured"));
        html.append("</div>");
        html.append("<div class='pa-mix-chart'>");
        for (InjuryMixRow row : rows) {
            html.append("<div class='pa-mix-row'>");
            html.append("<span class='pa-mix-label'>").append(escapeHtml(row.label)).append("</span>");
            html.append("<div class='pa-mix-track'>");
            html.append(mixSegment(row.fatalityPct(), DARK_BAR, "Fatality"));
            html.append(mixSegment(row.seriousPct(), COLOR_SERIOUS, "Serious"));
            html.append(mixSegment(row.otherPct(), COLOR_OTHER, "Other"));
            html.append(mixSegment(row.notInjuredPct(), COLOR_NOT_INJURED, "Not Injured"));
            html.append("</div></div>");
        }
        html.append("</div></div>");
        return html.toString();
    }

    // Builds one legend entry for the injury severity mix chart //
    private static String mixLegendItem(String color, String label) {
        return "<span><i class='pa-swatch' style='background:" + color + "'></i>"
                + escapeHtml(label) + "</span>";
    }

    // Builds one coloured segment in a stacked injury mix bar //
    private static String mixSegment(double pct, String color, String title) {
        if (pct <= 0) {
            return "";
        }
        double width = Math.max(pct, 2);
        return "<div class='pa-mix-segment chart-hoverable' style='width:" + width
                + "%;background:" + color + ";' data-label='" + escapeAttr(title)
                + "' data-val='" + escapeAttr(String.format("%.1f%%", pct)) + "'></div>";
    }

    // Builds the SVG people-involved-over-time line chart //
    private static String buildTrendChart(List<TrendPoint> points) {
        if (points.isEmpty()) {
            return "<p class='db-placeholder'>No trend data available for the selected filters.</p>";
        }
        final int width = 900;
        final int height = 220;
        final int padL = 56;
        final int padR = 20;
        final int padT = 20;
        final int padB = 36;
        final int plotW = width - padL - padR;
        final int plotH = height - padT - padB;

        long maxCount = points.stream().mapToLong(p -> p.count).max().orElse(1);
        if (maxCount <= 0) {
            maxCount = 1;
        }

        StringBuilder html = new StringBuilder();
        html.append("<div class='pa-trend-wrap' id='pa-trend-chart'>");
        html.append("<svg class='pa-trend-svg' viewBox='0 0 ").append(width).append(" ").append(height)
                .append("' role='img' aria-label='People involved over time'>");

        for (int i = 0; i <= 4; i++) {
            int y = padT + (plotH * i / 4);
            long tickVal = Math.round(maxCount * (4 - i) / 4.0);
            html.append("<line class='pa-trend-grid' x1='").append(padL).append("' y1='").append(y)
                    .append("' x2='").append(width - padR).append("' y2='").append(y).append("'/>");
            html.append("<text class='pa-trend-axis' x='").append(padL - 8).append("' y='").append(y + 4)
                    .append("' text-anchor='end'>").append(formatCount(tickVal)).append("</text>");
        }

        StringBuilder linePath = new StringBuilder();
        StringBuilder areaPath = new StringBuilder();
        for (int i = 0; i < points.size(); i++) {
            TrendPoint point = points.get(i);
            double x = padL + (points.size() == 1 ? plotW / 2.0 : (plotW * i / (points.size() - 1.0)));
            double y = padT + plotH - (point.count * plotH / (double) maxCount);
            if (i == 0) {
                linePath.append("M ").append(fmtCoord(x)).append(" ").append(fmtCoord(y));
                areaPath.append("M ").append(padL).append(" ").append(padT + plotH)
                        .append(" L ").append(fmtCoord(x)).append(" ").append(fmtCoord(y));
            } else {
                linePath.append(" L ").append(fmtCoord(x)).append(" ").append(fmtCoord(y));
                areaPath.append(" L ").append(fmtCoord(x)).append(" ").append(fmtCoord(y));
            }
            html.append("<circle class='pa-trend-point chart-hoverable' cx='").append(fmtCoord(x))
                    .append("' cy='").append(fmtCoord(y)).append("' r='4.5' data-label='")
                    .append(escapeAttr(point.period)).append("' data-val='")
                    .append(escapeAttr(formatCount(point.count) + " people")).append("'/>");
            html.append("<text class='pa-trend-year' x='").append(fmtCoord(x)).append("' y='")
                    .append(height - 8).append("' text-anchor='middle'>")
                    .append(escapeHtml(point.period)).append("</text>");
        }
        if (!points.isEmpty()) {
            double lastX = padL + (points.size() == 1 ? plotW / 2.0 : plotW);
            areaPath.append(" L ").append(fmtCoord(lastX)).append(" ").append(padT + plotH).append(" Z");
        }

        html.append("<path class='pa-trend-area' d='").append(areaPath).append("'/>");
        html.append("<path class='pa-trend-line' d='").append(linePath).append("'/>");
        html.append("</svg>");
        html.append("<div class='pa-trend-tip' id='pa-trend-tip' aria-hidden='true'>");
        html.append("<span class='pa-trend-tip-val'></span>");
        html.append("<span class='pa-trend-tip-label'></span>");
        html.append("</div></div>");
        return html.toString();
    }

    // Formats an SVG coordinate to two decimal places //
    private static String fmtCoord(double value) {
        return String.format("%.2f", value);
    }

    // Client-side date auto-formatting and trend chart tooltip behaviour //
    private static final String PAGE3B_SCRIPTS = """
        <script>
        (function () {
          function formatDateInput(el) {
            const digits = el.value.replace(/\\D/g, '').slice(0, 8);
            if (digits.length <= 2) {
              el.value = digits;
            } else if (digits.length <= 4) {
              el.value = digits.slice(0, 2) + '/' + digits.slice(2);
            } else {
              el.value = digits.slice(0, 2) + '/' + digits.slice(2, 4) + '/' + digits.slice(4);
            }
          }

          document.querySelectorAll('.pa-date-input').forEach(el => {
            el.addEventListener('input', () => formatDateInput(el));
          });

          const wrap = document.getElementById('pa-trend-chart');
          if (!wrap) return;
          const tip = document.getElementById('pa-trend-tip');
          const tipVal = tip && tip.querySelector('.pa-trend-tip-val');
          const tipLabel = tip && tip.querySelector('.pa-trend-tip-label');
          wrap.querySelectorAll('.pa-trend-point').forEach(point => {
            point.addEventListener('mouseenter', () => {
              if (!tip) return;
              tipVal.textContent = point.dataset.val || '';
              tipLabel.textContent = point.dataset.label || '';
              tip.classList.add('is-visible');
              tip.setAttribute('aria-hidden', 'false');
            });
            point.addEventListener('mousemove', (e) => {
              if (!tip) return;
              const rect = wrap.getBoundingClientRect();
              tip.style.left = (e.clientX - rect.left) + 'px';
              tip.style.top = (e.clientY - rect.top - 12) + 'px';
            });
            point.addEventListener('mouseleave', () => {
              if (!tip) return;
              tip.classList.remove('is-visible');
              tip.setAttribute('aria-hidden', 'true');
            });
          });
        })();
        </script>
        """;

    // Builds a grouped vertical bar chart comparing group rate to cohort average //
    private static String buildGroupedVBarChart(List<CompareBar> bars, int scaleMax) {
        if (bars.isEmpty()) {
            return "<p class='db-placeholder'>No chart data available for the selected filters.</p>";
        }
        StringBuilder html = new StringBuilder();
        html.append("<div class='pa-vbar-chart'>");
        for (CompareBar bar : bars) {
            int darkH = barHeightPct(bar.rate, scaleMax);
            int lightH = barHeightPct(bar.benchmark, scaleMax);
            html.append("<div class='pa-vbar-group chart-hoverable' data-label='")
                    .append(escapeAttr(bar.label)).append("' data-val='")
                    .append(escapeAttr(bar.rate + "% vs " + bar.benchmark + "% avg")).append("'>");
            html.append("<div class='pa-vbar-pair'>");
            html.append(vbar(darkH, DARK_BAR, fmtPct(bar.rate)));
            html.append(vbar(lightH, LIGHT_BAR, fmtPct(bar.benchmark)));
            html.append("</div>");
            html.append("<span class='pa-vbar-label'>").append(escapeHtml(bar.label)).append("</span>");
            html.append("</div>");
        }
        html.append("</div>");
        return html.toString();
    }

    // Builds one vertical bar in a grouped comparison chart //
    private static String vbar(int heightPct, String color, String label) {
        int px = Math.max((int) Math.round(VBAR_PLOT_HEIGHT * heightPct / 100.0), 8);
        return "<div class='pa-vbar' style='height:" + px + "px;background:" + color
                + ";'><span>" + label + "</span></div>";
    }

    // Builds one horizontal bar row with label and value //
    private static String hbarRow(int widthPct, String color, String series, String display) {
        int w = Math.max(widthPct, 3);
        return "<div class='pa-hbar-row chart-hoverable' data-label='" + escapeAttr(series)
                + "' data-val='" + escapeAttr(display) + "'>"
                + "<div class='pa-hbar-track'><div class='pa-hbar-fill chart-entrance' style='width:"
                + w + "%;background:" + color + ";'></div></div>"
                + "<span class='pa-hbar-val'>" + display + "</span></div>";
    }

    // Converts a value into a vertical bar height percentage //
    private static int barHeightPct(double value, int scaleMax) {
        if (scaleMax <= 0) {
            return 0;
        }
        return (int) Math.min(100, Math.round((value / scaleMax) * 100));
    }

    // Converts a value into a horizontal bar width percentage //
    private static int barWidthPct(double value, int scaleMax) {
        return barHeightPct(value, scaleMax);
    }

    // Formats a vs-average table cell with bold positive/negative delta //
    private static String vsAvgCell(double delta) {
        return "<span class='pa-vs-bold'>" + String.format("%+.1f%%", delta) + "</span>";
    }

    // Formats a percentage to one decimal place with a percent sign //
    private static String fmtPct(double value) {
        return String.format("%.1f%%", value);
    }

    // Formats a number with comma separators //
    private static String formatCount(long n) {
        return String.format("%,d", n);
    }

    // Builds one HTML option element for a filter dropdown //
    private static String option(String value, String selected, String label) {
        String sel = value.equals(selected) ? " selected" : "";
        return "<option value='" + value + "'" + sel + ">" + label + "</option>";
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

    // Escapes text for safe use in HTML attributes //
    private static String escapeAttr(String text) {
        return escapeHtml(text);
    }

    // Holds all loaded data for one people analysis render //
    private static class AnalysisData {
        boolean invalidDateRange;
        String dateFrom;
        String dateTo;
        CohortSummary summary;
        List<RiskRow> riskRows;
        List<OutlierRow> elevatedRoadUsers;
        SeriousInjuryChart seriousInjuryChart;
        SeriousInjuryChart hospRateChart;
        List<InjuryMixRow> injuryMix;
        List<TrendPoint> trendPoints;
    }

    // Cohort-wide totals and derived rate helpers //
    private static class CohortSummary {
        long total;
        long hospitalized;
        long serious;
        long fatalities;

        double hospRate() {
            return total > 0 ? hospitalized * 100.0 / total : 0;
        }

        double seriousRate() {
            return total > 0 ? serious * 100.0 / total : 0;
        }

        double fatalRate() {
            return total > 0 ? fatalities * 100.0 / total : 0;
        }
    }

    // Aggregated statistics for one road user, age, or gender group //
    private static class GroupStats {
        String label;
        long total;
        long hospitalized;
        long serious;
        long fatalities;
        long otherInjured;
        long notInjured;
        long male;
        long female;
        double avgAge;

        double hospRate() {
            return total > 0 ? hospitalized * 100.0 / total : 0;
        }

        double seriousRate() {
            return total > 0 ? serious * 100.0 / total : 0;
        }

        double fatalRate() {
            return total > 0 ? fatalities * 100.0 / total : 0;
        }
    }

    // One row in the derived risk comparison table //
    private static class RiskRow {
        String roadUserType;
        long total;
        double hospPct;
        double hospVsAvg;
        double fatalPct;
        double fatalVsAvg;
        long male;
        long female;
        double avgAge;
    }

    // Configuration and data for a grouped comparison bar chart //
    private static class SeriousInjuryChart {
        String title;
        String subtitle;
        List<CompareBar> bars;
        double benchmark;
        int scaleMax;
    }

    // One bar in a grouped vertical comparison chart //
    private static class CompareBar {
        String label;
        double rate;
        double benchmark;
    }

    // One road user type flagged as above cohort average //
    private static class OutlierRow {
        final String label;
        final double hospRate;
        final double hospBenchmark;
        final double fatalRate;
        final double fatalBenchmark;

        OutlierRow(String label, double hospRate, double hospBenchmark,
                double fatalRate, double fatalBenchmark) {
            this.label = label;
            this.hospRate = round1(hospRate);
            this.hospBenchmark = round1(hospBenchmark);
            this.fatalRate = round1(fatalRate);
            this.fatalBenchmark = round1(fatalBenchmark);
        }
    }

    // Injury severity proportions for one road user type //
    private static class InjuryMixRow {
        String label;
        long total;
        long fatalities;
        long serious;
        long other;
        long notInjured;

        double fatalityPct() {
            return pct(fatalities);
        }

        double seriousPct() {
            return pct(serious);
        }

        double otherPct() {
            return pct(other);
        }

        double notInjuredPct() {
            return pct(notInjured);
        }

        private double pct(long part) {
            return total > 0 ? round1(part * 100.0 / total) : 0;
        }
    }

    // One yearly data point in the trend chart //
    private static class TrendPoint {
        String period;
        long count;
    }
}
