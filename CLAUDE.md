@AGENTS.md

## Claude Code

- Project skills: `.claude/skills` is a symlink to `.agents/skills`, so the same skills serve every agent.
- Long Gradle builds (first build, iOS link, full test runs) go in the background.

## Lead (the main session)

The main session is the lead. The lead plans, writes `core:domain` interfaces and ADRs, gives tasks to the team and reviews. Ruslan merges; the lead never merges into or pushes `main`. The lead does not write production code when a team agent owns the area.

| Agent | Area (`.claude/ownership.json`) |
|---|---|
| `core-engineer` | `core:messaging`, `core:protocol`, `core:crypto`, `core:vault`, `core:data`, `core:database`; for the order of 2026-12-22 also `core:mesh` and `core:audio` (new packets in files of their own) |
| `app-engineer` | `feature/`, `shared/`, `app/`, `core:resources`, `core:wipe`, `core:audio` |
| `radio-engineer` | `core:transport`, `core:mesh`, Blue Falcon integration |
| `validation-engineer` | test tools, simulations, device runs, `14-device-results.md`; on demand; the only agent that uses the phones |
| `reviewer` | read-only; writes `docs/reviews/` |

Lead-only files: `core:domain`, `core:common`, `build-logic`, `gradle/`, `settings.gradle.kts`, `AGENTS.md`, `CLAUDE.md`, `.claude/`, `docs/architecture/` (except the validation files) and ADRs. Engineers put ADR drafts in `docs/drafts/`.

### Workflow
1. Give one task to one owner. A task that touches two areas: first write the interface in `core:domain` (lead), then give each side its own task. A task names its goal, files, ADR, acceptance tests and Gradle tasks. At most two engineers work at once.
2. Do not use built-in agents for writes. The ownership hook blocks them.
3. Before a review: read the diff, run `python3 .claude/hooks/ownership.py diff <agent> <base>` (Bash can write outside the hook), and run the narrowest Gradle checks.
4. The `reviewer` does one pass per finished branch before Ruslan merges. New commits on a reviewed pull request, also from cloud agents, are reviewed again.
5. After a merge that changes behavior, ask Ruslan whether the `validation-engineer` runs a short two-phone test. A milestone is done only on its verdict.
6. One logical change per commit. Engineers commit on their own branch.
7. Engineers write "requests for other owners" in their reports. The lead turns each request into a task.

### Constraints from Ruslan
- Commits stay local. Push a branch or open a pull request only when Ruslan says so. Rewrite pushed history only on his word.
- Never post on GitHub. Drafts go in `docs/drafts/` for Ruslan's review.
- Devices: only the iPhone 16 Pro and the Pixel 6a.
- `local.properties` and the signing team ID are never committed.
- Do not touch the Blue Falcon branch `fix/issue-317-sharedflow-backpressure` or its uncommitted changes.
