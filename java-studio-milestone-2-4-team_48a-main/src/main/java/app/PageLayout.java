package app;

/* Shared HTML layout for themed pages. */
public class PageLayout {

    public static String pageStart(String title, String activePage) {
        return "<html>"
                + "<head>"
                + "<meta charset='UTF-8'>"
                + "<title>" + title + " - Victorian Road Incident</title>"
                + "<link rel='stylesheet' type='text/css' href='common.css' />"
                + "</head>"
                + "<body>"
                + header(activePage);
    }

    public static String pageEnd() {
        return footer() + "</body></html>";
    }

    public static String pageTitle(String heading, String subtitle) {
        return """
            <div class='page-title-bar'>
                <div class='page-title-inner'>
                    <h1>"""
                + heading
                + "</h1><p>"
                + subtitle
                + "</p></div></div>";
    }

    private static String header(String activePage) {
        return """
            <header class='site-header'>
                <div class='header-inner'>
                    <a class='logo' href='/'>
                        <img class='logo-mark' src='logo.png' alt='Victorian Road Incident logo'>
                        Victorian Road Incident
                    </a>
                    <nav class='site-nav'>
                        <ul>
                            <li><a href='/'"""
                + navActive("home", activePage)
                + ">Home</a></li>"
                + "<li><a href='/mission'"
                + navActive("mission", activePage)
                + ">Mission</a></li>"
                + """
                            <li><a href='/conditions'>Accident Conditions</a></li>
                            <li><a href='/people'"""
                + navActive("people", activePage)
                + ">People &amp; Injuries</a></li>"
                + """
                            <li><a href='/atmospheric'>Atmospheric Analysis</a></li>
                            <li><a href='/peopleanalysis'"""
                + navActive("peopleanalysis", activePage)
                + ">People Analysis</a></li>"
                + """
                            <li><a href='/support'"""
                + navActive("support", activePage)
                + ">Support</a></li>"
                + """
                        </ul>
                    </nav>
                </div>
            </header>
        """;
    }

    private static String footer() {
        return """
            <footer class='site-footer'>
                <div class='footer-inner'>
                    <div class='footer-brand'>
                        <a class='logo' href='/'>
                            <img class='logo-mark' src='logo.png' alt='Victorian Road Incident logo'>
                            Victorian Road Incident
                        </a>
                        <p>A data-driven platform for understanding road incidents across Victoria.</p>
                    </div>
                    <div class='footer-col'>
                        <h4>HOME</h4>
                        <ul>
                            <li><a href='/'>Home</a></li>
                            <li><a href='/conditions'>Accident Conditions</a></li>
                            <li><a href='/people'>People &amp; Injuries</a></li>
                            <li><a href='/atmospheric'>Atmospheric Analysis</a></li>
                            <li><a href='/peopleanalysis'>People Analysis</a></li>
                        </ul>
                    </div>
                    <div class='footer-col'>
                        <h4>COMPANY</h4>
                        <ul>
                            <li><a href='/mission'>Mission</a></li>
                            <li><a href='/support'>Support Center</a></li>
                            <li><a href='/support#terms'>Terms &amp; Conditions</a></li>
                            <li><a href='/support#privacy'>Privacy Policy</a></li>
                        </ul>
                    </div>
                </div>
                <div class='footer-bottom'>
                    <div class='footer-social'>
                    </div>
                    <p class='footer-copy'>&copy; 2026 Victorian Road Incident. All Rights Reserved.</p>
                </div>
            </footer>
        """;
    }

    private static String navActive(String page, String activePage) {
        if (page.equals(activePage)) {
            return " class='active'";
        }
        return "";
    }
}
