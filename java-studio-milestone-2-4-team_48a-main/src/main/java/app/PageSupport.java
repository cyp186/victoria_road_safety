package app;

import io.javalin.http.Context;
import io.javalin.http.Handler;

public class PageSupport implements Handler {

    public static final String URL = "/support";

    private static final String SUPPORT_SCROLL_SPY_SCRIPT = """
        <script>
        (function () {
          const nav = document.getElementById('support-nav');
          const sections = document.querySelectorAll('.support-content .support-card');
          if (!nav || !sections.length) return;

          const links = [...nav.querySelectorAll('a')];

          function setActive(id) {
            links.forEach(function (link) {
              link.classList.toggle('active', link.getAttribute('href') === '#' + id);
            });
          }

          links.forEach(function (link) {
            link.addEventListener('click', function (e) {
              const target = document.querySelector(link.getAttribute('href'));
              if (!target) return;
              e.preventDefault();
              target.scrollIntoView({ behavior: 'smooth', block: 'start' });
              setActive(target.id);
            });
          });

          const navHeight = parseInt(
            getComputedStyle(document.documentElement).getPropertyValue('--nav-height'), 10
          ) || 64;
          const topOffset = navHeight + 24;

          function updateActiveFromScroll() {
            const last = sections[sections.length - 1];
            const nearBottom = window.innerHeight + window.scrollY
              >= document.documentElement.scrollHeight - 48;
            if (nearBottom && last) {
              setActive(last.id);
              return;
            }

            let current = sections[0].id;
            const scrollPos = window.scrollY + topOffset + 8;
            sections.forEach(function (section) {
              if (section.offsetTop <= scrollPos) {
                current = section.id;
              }
            });
            setActive(current);
          }

          const observer = new IntersectionObserver(updateActiveFromScroll, {
            root: null,
            rootMargin: '-' + topOffset + 'px 0px -55% 0px',
            threshold: 0
          });

          sections.forEach(function (section) {
            observer.observe(section);
          });

          window.addEventListener('scroll', updateActiveFromScroll, { passive: true });
          updateActiveFromScroll();
        })();
        </script>
        """;

    @Override
    public void handle(Context context) {
        String html = PageLayout.pageStart("Support Center", "support");
        html += """
            <div class='support-header'>
                <h1>Support Center</h1>
                <div class='support-accent' aria-hidden='true'></div>
                <p>Your hub for help, policies, and resources. Everything you need to explore Victorian road incident data with confidence.</p>
            </div>

            <div class='support-layout'>
                <aside class='support-sidebar'>
                    <nav id='support-nav'>
                        <a href='#help-center' class='active'>Help Center</a>
                        <a href='#terms'>Terms of Service</a>
                        <a href='#privacy'>Privacy Policy</a>
                        <a href='#cookies'>Cookies</a>
                        <a href='#data-sources'>Data Sources</a>
                    </nav>
                </aside>

                <div class='support-content'>
                    <section class='support-card' id='help-center'>
                        <h2>Help Center</h2>
                        <div class='support-faq'>
                            <p><strong>Q:</strong> How do I explore accident data by road conditions?<br>
                            <strong>A:</strong> Go to Accident Conditions, choose filters for road surface, weather, and lighting, then click Search to view summaries and charts.</p>
                            <p><strong>Q:</strong> How can I analyse people and injury outcomes?<br>
                            <strong>A:</strong> Open People &amp; Injuries to filter by gender and age group, then review the distribution charts and detailed statistics table.</p>
                            <p><strong>Q:</strong> What is Atmospheric Analysis used for?<br>
                            <strong>A:</strong> It compares selected conditions against Victoria-wide averages to highlight elevated risk areas and road types.</p>
                            <p><strong>Q:</strong> Can I compare demographic groups in depth?<br>
                            <strong>A:</strong> Yes. Use People Analysis for multi-dimensional views combining age, gender, road user type, and vehicle type.</p>
                            <p><strong>Q:</strong> Where does the data come from?<br>
                            <strong>A:</strong> Records are sourced from validated Department of Transport and Planning road incident data for Victoria.</p>
                        </div>
                    </section>

                    <section class='support-card' id='terms'>
                        <h2>Terms of Service</h2>
                        <p>This is a university project hosted by the Java Programming Studio course. By using Victorian Road Incident, you agree that all content and features are for educational and informational purposes only. The platform presents validated public road safety data in an unbiased manner and does not constitute official transport policy or legal advice. Do not use this demo system for real-world safety decisions without consulting authoritative sources.</p>
                    </section>

                    <section class='support-card' id='privacy'>
                        <h2>Privacy Policy</h2>
                        <p>We respect your privacy. This project does not collect personal information beyond what is required for basic site functionality in a classroom setting. Road incident records displayed on the platform are aggregated and anonymised as provided in the official dataset. No individual identities from crash records are intentionally exposed through this application.</p>
                    </section>

                    <section class='support-card' id='cookies'>
                        <h2>Cookies</h2>
                        <p>This site may use minimal session or preference cookies to support navigation and filter selections during your visit. No cookies are used for advertising. If cookies are implemented in a future version, users will be able to manage preferences through their browser settings.</p>
                    </section>

                    <section class='support-card' id='data-sources'>
                        <h2>Data Sources</h2>
                        <p>Road incident data is maintained by the Department of Transport and Planning (DTP) and reflects validated records of reported road crashes in Victoria. This platform joins accident, person, vehicle, road surface, atmospheric, and light condition data to support transparent analysis aligned with Victoria's Safe System road safety goals.</p>
                    </section>
                </div>
            </div>
        """;
        html += SUPPORT_SCROLL_SPY_SCRIPT;
        html += PageLayout.pageEnd();
        context.html(html);
    }
}
