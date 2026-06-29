package app;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import io.javalin.http.Context;
import io.javalin.http.Handler;

// Level 1B mission page: hero, how-to guide, and personas //
public class Page1B implements Handler {

    public static final String URL = "/mission";

    // Client-side parallax, smooth scroll, and scroll-reveal animations //
    private static final String MISSION_PARALLAX_SCRIPT = """
        <script>
        (function () {
          const bg = document.getElementById('mission-parallax-bg');
          const hero = document.querySelector('.mission-parallax-hero');
          if (bg && hero && !window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
            let ticking = false;
            function updateParallax() {
              const progress = Math.min(window.scrollY / (hero.offsetHeight || 1), 1);
              bg.style.backgroundPosition = 'center ' + (35 + progress * 25) + '%';
              ticking = false;
            }
            window.addEventListener('scroll', function () {
              if (!ticking) {
                requestAnimationFrame(updateParallax);
                ticking = true;
              }
            }, { passive: true });
            window.addEventListener('resize', updateParallax);
            updateParallax();
          }

          function scrollToHowTo() {
            const target = document.getElementById('how-to-use');
            if (target) target.scrollIntoView({ behavior: 'smooth', block: 'start' });
          }

          document.querySelectorAll('[data-scroll-to-how-to]').forEach(function (el) {
            el.addEventListener('click', function (e) {
              e.preventDefault();
              scrollToHowTo();
            });
          });

          if (!window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
            document.documentElement.classList.add('mission-reveal-ready');

            const revealObserver = new IntersectionObserver(function (entries, observer) {
              entries.forEach(function (entry) {
                if (entry.isIntersecting) {
                  entry.target.classList.add('is-visible');
                  observer.unobserve(entry.target);
                }
              });
            }, { threshold: 0.12, rootMargin: '0px 0px -5% 0px' });

            document.querySelectorAll('.scroll-reveal').forEach(function (el) {
              revealObserver.observe(el);
              const rect = el.getBoundingClientRect();
              if (rect.top < window.innerHeight && rect.bottom > 0) {
                el.classList.add('is-visible');
              }
            });
          } else {
            document.querySelectorAll('.scroll-reveal').forEach(function (el) {
              el.classList.add('is-visible');
            });
          }
        })();
        </script>
        """;

    // Main handler: loads database content and assembles the full mission page //
    @Override
    public void handle(Context context) throws Exception {
        String html = PageLayout.pageStart("Mission Statement", "mission");

        Connection connection = null;
        String missionText = null;
        try {
            connection = DriverManager.getConnection(JDBCConnection.DATABASE);
            Statement statement = connection.createStatement();
            statement.setQueryTimeout(30);

            try {
                ResultSet missionResult = statement.executeQuery(
                    "SELECT content_text FROM MissionContent WHERE content_key = 'mission'"
                );
                if (missionResult.next()) {
                    missionText = missionResult.getString("content_text");
                }
            } catch (Exception ignored) {
            }

            html += buildParallaxHero(missionText);
            html += "<main class='mission-page-main'>";

            html += buildHowToSection(statement);

            html += "<div class='card'>";
            html += "<h2 class='scroll-reveal'>Target User Groups</h2>";
            html += "<div class='persona-grid'>";
            try {
                Statement personaStmt = connection.createStatement();
                ResultSet personaResult = personaStmt.executeQuery(
                    "SELECT persona_name, persona_role, description FROM Personas ORDER BY persona_id"
                );
                int personaIndex = 0;
                while (personaResult.next()) {
                    html += "<div class='persona-card scroll-reveal' style='--reveal-delay: "
                            + (personaIndex * 90)
                            + "ms'>";
                    html += "<div class='p-name'>" + escapeHtml(personaResult.getString("persona_name")) + "</div>";
                    html += "<p class='p-role'>" + escapeHtml(personaResult.getString("persona_role")) + ". "
                            + escapeHtml(personaResult.getString("description")) + "</p>";
                    html += "</div>";
                    personaIndex++;
                }
            } catch (Exception e) {
                html += "<p class='db-placeholder'>Persona data not available.</p>";
            }
            html += "</div></div>";

        } catch (Exception e) {
            html += buildParallaxHero(null);
            html += "<main class='mission-page-main'>";
            html += "<div class='card'><p>Database connection error: " + escapeHtml(e.getMessage()) + "</p></div>";
        } finally {
            if (connection != null) {
                try {
                    connection.close();
                } catch (Exception ignored) {
                }
            }
        }

        html += "</main>";
        html += MISSION_PARALLAX_SCRIPT;
        html += PageLayout.pageEnd();
        context.html(html);
    }

    // Builds the How to Use section with intro and three steps from the database 
    private static String buildHowToSection(Statement statement) throws Exception {
        String intro = fetchMissionContent(statement, "how_to_use");

        StringBuilder html = new StringBuilder();
        html.append("<section class='mission-how-to' id='how-to-use'>");
        html.append("<h2 class='scroll-reveal' style='--reveal-delay: 80ms'>How to Use This Platform</h2>");
        html.append("<p class='how-to-intro scroll-reveal' style='--reveal-delay: 160ms'>");
        if (intro != null) {
            html.append(escapeHtml(intro));
        }
        html.append("</p>");

        html.append(howToFeature(
                "01", false, 0,
                "how-to-accident.png", "Accident scene with warning triangle and caution tape",
                fetchMissionContent(statement, "how_to_step_1_title"),
                fetchMissionContent(statement, "how_to_step_1_text")));
        html.append(howToFeature(
                "02", true, 1,
                "how-to-people.png", "Paramedics with medical trauma bag at an incident scene",
                fetchMissionContent(statement, "how_to_step_2_title"),
                fetchMissionContent(statement, "how_to_step_2_text")));
        html.append(howToFeature(
                "03", false, 2,
                "how-to-highway.png", "Aerial view of a multi-level highway interchange",
                fetchMissionContent(statement, "how_to_step_3_title"),
                fetchMissionContent(statement, "how_to_step_3_text")));

        html.append("</section>");
        return html.toString();
    }

    // Fetches a single text value from MissionContent by content_key //
    private static String fetchMissionContent(Statement statement, String contentKey) {
        try {
            ResultSet result = statement.executeQuery(
                "SELECT content_text FROM MissionContent WHERE content_key = '" + contentKey + "'"
            );
            if (result.next()) {
                String text = result.getString("content_text");
                if (text != null && !text.isBlank()) {
                    return text;
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    // Builds one zigzag how-to row with image, step number, and text //
    private static String howToFeature(String num, boolean reverse, int stepIndex, String imageSrc,
            String imageAlt, String title, String description) {
        String reverseClass = reverse ? " how-to-feature--reverse" : "";
        String titleHtml = title != null ? escapeHtml(title) : "";
        String descriptionHtml = description != null ? escapeHtml(description) : "";
        return """
            <div class='how-to-feature scroll-reveal"""
                + reverseClass
                + "' style='--reveal-delay: "
                + (stepIndex * 100)
                + "ms'>"
                + "<div class='how-to-feature-media'>"
                + "<img class='how-to-feature-img' src='"
                + imageSrc
                + "' alt='"
                + escapeHtml(imageAlt)
                + "' loading='lazy'>"
                + "</div>"
                + "<div class='how-to-feature-body'>"
                + "<span class='how-to-num'>"
                + num
                + "</span>"
                + "<div class='how-to-accent'></div>"
                + "<h3>"
                + titleHtml
                + "</h3>"
                + "<p>"
                + descriptionHtml
                + "</p>"
                + "</div></div>";
    }

    // Builds the parallax hero banner at the top of the page //
    private static String buildParallaxHero(String missionText) {
        String lead = missionText != null && !missionText.isBlank()
                ? escapeHtml(missionText)
                : "<span class='db-placeholder'>Mission statement not available.</span>";

        return """
            <section class='mission-parallax-hero' aria-label='Mission hero'>
                <div class='mission-parallax-bg' id='mission-parallax-bg' role='presentation'></div>
                <div class='mission-parallax-dim' role='presentation'></div>
                <div class='mission-parallax-content'>
                    <p class='section-label'>About</p>
                    <h1>Our Mission</h1>
                    <p class='mission-parallax-lead'>"""
                + lead
                + """
                    </p>
                    <div class='mission-parallax-actions'>
                        <a href='#how-to-use' class='btn mission-hero-btn' data-scroll-to-how-to>Learn More</a>
                    </div>
                </div>
                <a href='#how-to-use' class='mission-scroll-indicator' data-scroll-to-how-to
                   aria-label='Scroll to How to Use This Platform'>
                    <span class='mission-scroll-label'>Scroll</span>
                    <span class='mission-scroll-chevron' aria-hidden='true'>&#8964;</span>
                </a>
            </section>
            """;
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
}
