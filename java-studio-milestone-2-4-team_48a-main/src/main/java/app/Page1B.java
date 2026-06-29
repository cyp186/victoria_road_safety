package app;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import io.javalin.http.Context;
import io.javalin.http.Handler;

// Level 1B mission page: hero, how-to guide, personas, and development team //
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

            html += "<div class='card'>";
            html += "<h2 class='scroll-reveal'>Development Team</h2>";
            html += "<div class='team-grid'>";
            try {
                Statement teamStmt = connection.createStatement();
                ResultSet teamResult = teamStmt.executeQuery(
                    "SELECT full_name, student_id, github_url, linkedin_url FROM TeamMembers ORDER BY full_name"
                );
                int teamIndex = 0;
                while (teamResult.next()) {
                    String cardClass = (teamIndex % 2 == 0) ? "purple" : "dark";
                    html += "<article class='team-card " + cardClass + " scroll-reveal scroll-reveal--fade' style='--reveal-delay: "
                            + (teamIndex * 90)
                            + "ms'>";
                    html += "<h3 class='tc-name'>" + escapeHtml(teamResult.getString("full_name")) + "</h3>";
                    html += "<p class='tc-id'>Student ID: " + escapeHtml(teamResult.getString("student_id")) + "</p>";
                    html += "<p class='tc-bio'>Member of Studio Group 48 in Java Programming Studio course</p>";
                    html += buildTeamSocialLinks(
                            teamResult.getString("github_url"),
                            teamResult.getString("linkedin_url"));
                    html += "</article>";
                    teamIndex++;
                }
            } catch (Exception e) {
                html += "<p class='db-placeholder'>Team data not available.</p>";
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

    // Builds GitHub and LinkedIn icon links for a team member card //
    private static String buildTeamSocialLinks(String githubUrl, String linkedinUrl) {
        boolean hasGithub = isValidUrl(githubUrl);
        boolean hasLinkedin = isValidUrl(linkedinUrl);
        if (!hasGithub && !hasLinkedin) {
            return "";
        }

        StringBuilder links = new StringBuilder("<div class='tc-social'>");
        if (hasGithub) {
            links.append(socialLink(githubUrl.trim(), "GitHub profile", GITHUB_ICON_SVG));
        }
        if (hasLinkedin) {
            links.append(socialLink(linkedinUrl.trim(), "LinkedIn profile", LINKEDIN_ICON_SVG));
        }
        links.append("</div>");
        return links.toString();
    }

    // Builds one social link anchor with icon SVG //
    private static String socialLink(String url, String label, String iconSvg) {
        return "<a class='tc-social-link' href='" + escapeAttr(url) + "' target='_blank'"
                + " rel='noopener noreferrer' aria-label='" + escapeAttr(label) + "'>"
                + iconSvg + "</a>";
    }

    // Returns true when a non-blank http or https URL is provided //
    private static boolean isValidUrl(String url) {
        if (url == null || url.isBlank()) {
            return false;
        }
        String trimmed = url.trim();
        return trimmed.startsWith("http://") || trimmed.startsWith("https://");
    }

    private static final String GITHUB_ICON_SVG = """
        <svg viewBox='0 0 24 24' fill='currentColor' aria-hidden='true'>
            <path d='M12 0C5.37 0 0 5.37 0 12c0 5.3 3.438 9.8 8.205 11.385.6.113.82-.258.82-.577
                0-.285-.01-1.04-.015-2.04-3.338.724-4.042-1.61-4.042-1.61-.546-1.387-1.333-1.756-1.333-1.756
                -1.09-.745.083-.729.083-.729 1.205.084 1.84 1.236 1.84 1.236 1.07 1.834 2.807 1.304 3.492.997
                .107-.775.418-1.305.762-1.604-2.665-.303-5.466-1.332-5.466-5.93 0-1.31.468-2.38 1.236-3.22
                -.124-.303-.536-1.524.117-3.176 0 0 1.008-.322 3.301 1.23a11.5 11.5 0 0 1 3.003-.404c1.018.005
                2.045.138 3.003.404 2.291-1.552 3.297-1.23 3.297-1.23.655 1.652.243 2.873.12 3.176.77.84 1.235
                1.91 1.235 3.22 0 4.61-2.807 5.624-5.479 5.921.43.372.823 1.102.823 2.222 0 1.604-.015 2.896
                -.015 3.286 0 .315.21.694.825.576C20.565 21.795 24 17.295 24 12 24 5.37 18.63 0 12 0z'/>
        </svg>""";

    private static final String LINKEDIN_ICON_SVG = """
        <svg viewBox='0 0 24 24' fill='currentColor' aria-hidden='true'>
            <path d='M20.447 20.452h-3.554v-5.569c0-1.328-.027-3.037-1.852-3.037-1.853 0-2.136 1.445-2.136
                2.939v5.667H9.351V9h3.414v1.561h.046c.477-.9 1.637-1.85 3.37-1.85 3.601 0 4.267 2.37 4.267
                5.455v6.286zM5.337 7.433a2.062 2.062 0 0 1-2.063-2.065 2.064 2.064 0 1 1 2.063 2.065zm1.782
                13.019H3.555V9h3.564v11.452zM22.225 0H1.771C.792 0 0 .774 0 1.729v20.542C0 23.227.792 24
                1.771 24h20.451C23.2 24 24 23.227 24 22.271V1.729C24 .774 23.2 0 22.222 0h.003z'/>
        </svg>""";

    // Escapes text for safe use in HTML attributes //
    private static String escapeAttr(String text) {
        return escapeHtml(text);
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
