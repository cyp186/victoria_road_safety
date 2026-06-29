# Victorian Road Incident

A data-driven web application for exploring road safety trends across Victoria, Australia. Built as a full-stack Java project, it turns a large SQLite dataset of recorded incidents into an interactive dashboard with filtering, visualisations, and narrative content for public awareness.

**Repository:** [github.com/cyp186/victoria_road_safety](https://github.com/cyp186/victoria_road_safety)

---

## Overview

Victorian Road Incident helps users understand patterns in road crashes — from high-level state snapshots to detailed demographic and injury analysis. The app queries a real accident database at request time and renders server-generated HTML with custom charts, responsive layouts, and a cohesive purple-themed UI.

This project was developed as part of **Java Programming Studio** at RMIT University and extended into a portfolio piece demonstrating backend development, SQL analytics, and front-end presentation in a single codebase.

---

## Features

### Home
- Victoria-wide KPI snapshot (year-on-year accident rate and total recorded incidents)
- Interactive donut charts for gender, age group, and speed zone distributions
- Policy measures section and expandable FAQ

### Mission
- Parallax hero with mission statement loaded from the database
- Step-by-step platform guide with imagery
- Target user personas for policymakers, researchers, and the public

### People & Injuries
- Filter by gender, age group, and year
- Animated stat cards, pie charts, and bar charts
- Sortable statistics table with injury and hospitalisation breakdowns

### People Analysis
- Multi-dimensional filters (age, road user type, injury level, hospitalisation, date range)
- Discovery charts, trend analysis, and risk comparison tables
- Dynamic insight summaries driven by the active filter set

### Support
- Help centre, terms of service, and privacy policy

---

## Tech Stack

| Layer | Technology |
|-------|------------|
| Language | Java 17 |
| Web framework | [Javalin](https://javalin.io/) 3.x |
| Database | SQLite (`Road_Accidents v2.0.db`) |
| Data access | JDBC |
| Build | Maven |
| Styling | Custom CSS (Inter, responsive layout) |

---

## Architecture

```
Browser  →  Javalin HTTP server (port 7001)
              ├── Route handlers (one class per page)
              ├── JDBC queries against SQLite
              └── Server-rendered HTML + static CSS/images
```

Each page is a `Handler` class that runs SQL queries, assembles HTML strings, and returns a response. Shared layout, chart utilities, and formatting live in `PageLayout` and `PageUtils`. Static assets are served from `src/main/resources`.

---

## Getting Started

### Prerequisites
- Java 17 or later
- Maven 3.6+
- The SQLite database file in `/database` (included in the repo)

### Run locally

```bash
# Clone the repository
git clone https://github.com/cyp186/victoria_road_safety.git
cd victoria_road_safety

# Build and run
mvn compile exec:java -Dexec.mainClass=app.App
```

Open **http://localhost:7001** in your browser.

### Run from VS Code / Cursor
1. Open the project root (the folder containing `pom.xml`)
2. Let the Java extension import the Maven project
3. Use the **Launch App** run configuration, or run `App.java` via Maven

---

## Project Structure

```
├── database/                  SQLite database files
├── src/main/
│   ├── java/app/              Application source (routes, pages, utilities)
│   └── resources/
│       ├── css/               Stylesheets
│       └── images/            Logos and page imagery
├── pom.xml                    Maven dependencies and build config
└── README.md
```

---

## What This Project Demonstrates

- **SQL analytics** — aggregations, filtering, joins, and grouped queries over a large real-world dataset
- **Server-side web development** — routing, request handling, and dynamic HTML generation without a separate front-end framework
- **Data visualisation** — SVG donut charts, bar charts, and animated stat cards built by hand
- **UI/UX** — responsive design, parallax hero, scroll reveals, tooltips, and accessible navigation
- **Software structure** — separation of layout, utilities, and page handlers in a maintainable Maven project

---

## Dataset

The application uses Victorian road accident records spanning multiple years, including person, vehicle, location, and condition data. The database is provided for educational use as part of the university studio project.

---

## License & Acknowledgements

Course starter framework and dataset provided by RMIT University (School of Computing Technologies).

Original starter authors: Dr. Halil Ali, Dr. Timothy Wiley, Prof. Santha Sumanasekara.
