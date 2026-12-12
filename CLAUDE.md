# CLAUDE.md

**Name:** casehub-fsitrading

## CaseHub Platform Context

This repo is one of 31 in the CaseHub platform — a multi-repo Quarkus/Java
infrastructure stack for accountable multi-agent AI systems. You are working
in ONE repo. Other repos own adjacent capabilities. Before designing anything,
check what already exists and where boundaries are.

**Pre-release discipline:**
- Best design is paramount — APIs can change across repos. No backward compatibility constraints.
- Right work in the right repo. Check platform docs first: does this already exist? Is this the right owner?
- Check decisions against the platform for coherence. Don't reinvent what another repo provides.

**Documentation — read via parent, write locally:**

Read all docs — including this repo's — through parent:
- `../parent/docs/INDEX.md` — start here, links to every repo and topic
- `../parent/docs/brief/PLATFORM-BRIEF.md` — full capability catalog
- `../parent/docs/repos/<name>/` — any repo's guides via submodule
- GitHub fallback: `https://raw.githubusercontent.com/casehubio/parent/main/docs/`

Parent aggregates all 31 repos as submodules under `docs/repos/<name>/`.
That includes this repo — don't follow links back into your own repo
through parent; you're already here.

Parent is READ-ONLY. Never commit or write to parent.

Write guide updates to this repo's local copies:
- `docs/guides/consumer-guide.md`
- `docs/guides/contributor-guide.md`

CI syncs local guides into parent's copies automatically.

---

## Project Type

**Type:** java
**Stack:** Java 21 (on Java 26 JVM), Quarkus 3.39.3

---

## Work Tracking

**Issue tracking:** enabled
**Repository:** casehubio/fsitrading

All commits reference an issue — `Refs #N` or `Closes #N`.

---

## Routing

| Artifact       | Destination | Notes |
|----------------|-------------|-------|
| adr            | project     | `docs/adr/` — promoted at epic close |
| specs          | project     | `docs/specs/` — promoted at epic close |
| blog           | project     | `docs/blog/` — promoted at work end |
| plans          | workspace   | stay permanently |
| design         | workspace   | epic journal stays permanently |
| snapshots      | workspace   | stay permanently |
| handover       | workspace   | |

---

## Documentation Index

| Topic | Document | Section |
|-------|----------|---------|
| Module structure | `docs/guides/contributor-guide.md` | §Module Structure |
| Strategy arena pipeline | `docs/guides/contributor-guide.md` | §Architecture |
| Ledger integration | `docs/guides/contributor-guide.md` | §Ledger Integration |
| Trust scoring | `docs/guides/contributor-guide.md` | §Trust Scoring |
| Strategy agents | `docs/guides/contributor-guide.md` | §Strategy Agents |
| JPA entities | `docs/guides/contributor-guide.md` | §JPA Entities |
| Current state & REST API | `docs/guides/consumer-guide.md` | §Current State |
| Domain model (API module) | `docs/guides/consumer-guide.md` | §Domain Model |
| Trade deliberation (C3) | `docs/guides/consumer-guide.md` | §C3 — Trade Deliberation |
| Domain background | `docs/DOMAIN.md` | — |

---

## Build & Test

```bash
mvn --batch-mode install                 # build all modules
mvn --batch-mode install -DskipTests     # compile only
```

**Versions:** Quarkus `3.39.3`, casehub `0.4-SNAPSHOT`.

**Use `mvn` not `./mvnw`** — wrapper not configured.

**Multi-module scoping:** `-pl <module> -am`. With `-Dtest=ClassName`, add `-Dsurefire.failIfNoSpecifiedTests=false`.

---

## Application Layer Rule

This is an application, not a framework. If the capability requires knowledge of
financial markets, trading strategies, or financial regulation (MiFID II, Dodd-Frank, MAR),
it belongs here. If it is purely about cases, commitments, trust, or audit records,
it belongs in the foundation.

---

## Critical Gotchas

- **ArenaEndToEndTest is pre-existing flaky.** Known issue — not blocking CI.
- **Strategy agents must return `WorkerResult`.** Use `WorkerResult.of(Map.of(...))`.

---

## IntelliJ MCP Tools

`mcp__intellij-index__*` only — `mcp__intellij__*` is disabled (memory leak). Use
`mcp__intellij-index__*` for all code navigation. Check availability at session start.

---

## Writing Style Guide

Blog and diary entries: load `~/claude-workspace/writing-styles/blog-technical.md` before drafting.
