package app;

import io.javalin.http.Context;
import io.javalin.http.Handler;

/*  Custom 404 page for routes that have not been created. */
public class PageNotFound implements Handler {

    @Override
    public void handle(Context context) {
        context.status(404);

        String html = PageLayout.pageStart("Page Not Found", null);
        html += PageLayout.pageTitle(
                "This page does not exist",
                "The page you requested could not be found."
        );
        html += """
            <main>
                <div class='info-block'>
                    <p>Please check the URL or return to the homepage to continue browsing Victorian Road Incident.</p>
                    <p><a href='/'>Return to Home</a></p>
                </div>
            </main>
        """;
        html += PageLayout.pageEnd();

        context.html(html);
    }
}
