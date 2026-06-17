# Contributing to SerpAPI Review Tracker

Thanks for helping improve this project! All experience levels are welcome — bug fixes, docs, tests, refactors, and **frontend/UI work** are encouraged.

## Ways to contribute

- Fix bugs or improve Java code
- Improve README and examples
- Add tests (`mvn test` must pass)
- Propose or build a **web UI** on top of the CLI output (CSV, cache JSON, or summaries)
- Open a Discussion to pitch larger ideas before a big PR

## Getting started

1. **Fork** the repo and clone your fork
2. **Create a branch** from `master`:

   ```bash
   git checkout -b fix/short-description
   ```

3. **Set up locally**
   - Java 17+
   - Maven 3.8+
   - Copy `.env.example` → `.env` and add your own SerpAPI key (never commit `.env`)

4. **Run tests**

   ```bash
   mvn test
   ```

5. **Open a Pull Request** against `master` with a clear description

## Pull request guidelines

- Keep PRs focused — one feature or fix per PR
- Do **not** commit:
  - `.env`, API keys, or secrets
  - `*_reviews_cache.json`, `.cache/`, `history/`, `summaries/`, or CSV exports
  - `target/` or IDE files (`.idea/`)
- Update README if you change commands or env vars
- CI must pass before merge

## Frontend / UI contributions

There is no frontend in this repo yet. If you want to build one:

1. Open an **Issue** or **Discussion** describing:
   - Stack (e.g. React, Next.js, Vue)
   - Whether it reads local files, calls SerpAPI directly, or wraps the Java CLI
2. Wait for a quick thumbs-up so we don't duplicate effort
3. A separate repo (e.g. `serpapi-review-tracker-ui`) is fine — we can link it from the README

Goal: visualize review trends, star distribution, and projections — not replace the CLI core unless discussed first.

## Code style

- Match existing Java style in `com.reviewtracker`
- Keep imports at the top of files
- Add tests for non-trivial logic when possible

## Questions?

Open a [Discussion](https://github.com/afaqahmadijaz/serpapi-review-tracker/discussions) or an Issue labeled `question`.

## License

By contributing, you agree that your contributions will be licensed under the [MIT License](LICENSE).
