# Repository instructions

## Changelog and versioning

- Maintain the root `CHANGELOG.md` in English using Keep a Changelog sections: Added, Changed, Deprecated, Removed, Fixed, Security. Keep entries concise, factual, and user- or maintainer-relevant.
- In the same change that introduces a notable feature, fix, compatibility change, behavior change, migration, or substantial architectural change, update the appropriate section under `[Unreleased]`. Do not wait for a separate documentation task.
- Consolidate related entries; do not dump commit messages, list every trivial edit, or invent completed work or successful tests.
- Use `version` in `composeApp/build.gradle.kts` as the single source of truth for the application version. Desktop packageVersion and Android versionName must remain derived from it.
- Do not bump the version for every commit. When preparing a requested release or explicit version milestone, use Semantic Versioning appropriate to the project's pre-1.0 status: patch for fixes, minor for notable features or breaking changes during initial development. Document breaking changes explicitly.
- On a version bump, move the relevant Unreleased entries into a dated version section, retain an empty Unreleased heading, and update comparison links if applicable. Never rewrite historical entries except to correct factual errors.
- Increase Android versionCode monotonically for each distributable Android release; do not reset or reuse a released code.
- Do not create Git tags or publish releases unless requested. Distinguish implemented features from unverified behavior; report actual build/test results and outstanding limitations.
- Before completing any task, check whether the changelog and documentation need updating. Mention changelog/version changes in the final summary.

## Project guardrails

- Preserve offline-first operation and local storage.
- Share domain logic and UI where practical between Desktop and Android; isolate platform-specific integration.
- Do not introduce Material UI as the default design system or rewrite the analytics/database/import layers for UI-only tasks.
- Run relevant tests and builds when feasible, and report checks that could not be performed.
