# SerpAPI Review Tracker

A Java CLI that fetches **Google Maps** and **Yelp** reviews through [SerpAPI](https://serpapi.com/), caches them locally, exports CSV history, and computes rating statistics with target-average projections.

## Features

- **Google Maps reviews** — incremental fetch or full backfill with token-based pagination
- **Yelp reviews** — offset-based pagination with optional rating filter
- **Local JSON cache** — deduplication by `review_id` (stored in `.cache/`, never committed)
- **CSV export** — appended history in `history/`
- **Summary reports** — timestamped stats in `summaries/`
- **Rating projections** — estimate how many future reviews are needed to reach a target average

## Requirements

- Java 17+
- Maven 3.8+
- A [SerpAPI](https://serpapi.com/) account and API key

## Quick start

1. **Clone the repository**

   ```bash
   git clone https://github.com/afaqahmadijaz/serpapi-review-tracker.git
   cd serpapi-review-tracker
   ```

   > If you cloned before the repo was renamed, GitHub redirects the old URL (`gmaps-reviews-tracker`) automatically.

2. **Configure environment variables**

   ```bash
   cp .env.example .env
   ```

   Fill in your values, then export them in your shell (or load `.env` via your IDE):

   ```bash
   export SERPAPI_API_KEY=your_key
   export SERPAPI_PLACE_ID=your_google_place_id
   ```

3. **Run**

   ```bash
   mvn exec:java -Dexec.args="google"
   ```

## Usage

### Google Maps reviews

```bash
export SERPAPI_PLACE_ID=your_google_place_id
mvn exec:java -Dexec.args="google"
```

### Yelp reviews

```bash
export SERPAPI_YELP_PLACE_ID=your_yelp_place_id
mvn exec:java -Dexec.args="yelp"
```

### Run tests

```bash
mvn test
```

## Finding your Place ID

| Platform | How |
|----------|-----|
| **Google Maps** | Search your business on Google Maps, then use SerpAPI’s [Google Maps API](https://serpapi.com/google-maps-api) or inspect the `place_id` from a Maps / SerpAPI response. |
| **Yelp** | Use the business ID from the Yelp URL or SerpAPI’s Yelp search results. |

## Environment variables

| Variable | Required | Default | Description |
|----------|----------|---------|-------------|
| `SERPAPI_API_KEY` | Yes | — | SerpAPI API key |
| `SERPAPI_PLACE_ID` | Google | — | Google Maps place ID |
| `SERPAPI_YELP_PLACE_ID` | Yelp | — | Yelp business place ID |
| `TARGET_AVG` | No | `4.60` | Target average for projections |
| `PROJECTION_STAR` | No | `5` | Star rating assumed for future reviews |
| `QUERY` | No | — | Optional text filter inside reviews |
| `FORCE_FULL_BACKFILL` | No | `false` | Rebuild Google cache from scratch and reset Google CSV |
| `YELP_RATING` | No | — | Rating filter, e.g. `5` or `5,4,3` |

## Output directories (local only, gitignored)

| Path | Purpose |
|------|---------|
| `.cache/` | JSON review caches for deduplication |
| `history/` | CSV exports appended on each run |
| `summaries/` | Human-readable summary text files |

## How it works

```
CLI (google | yelp)
  → SerpAPI HTTP client
  → Paginated fetch (incremental or full backfill)
  → Merge into local JSON cache
  → Append new reviews to CSV
  → Compute stats + write summary
```

On the first Google run (empty cache), the tool performs a **full backfill**. Later runs fetch only **new** reviews until a known `review_id` is seen.

## Disclaimer

This tool is provided as-is. You are responsible for complying with [SerpAPI’s terms](https://serpapi.com/terms), Google and Yelp platform policies, and applicable privacy laws when fetching, storing, or using review data.

## License

MIT — see [LICENSE](LICENSE).
