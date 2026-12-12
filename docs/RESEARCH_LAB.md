# AI Research Lab (AURA 11.0)

Package: `com.aura.aura_ui.collective` — `ResearchLab.kt`
Pure logic, self-contained. No network calls in this package; fetching
sources is done by the app's existing configured providers/browser, and the
results are recorded here.

## Workflow state machine

`QUESTION → PLAN → SOURCES → EVIDENCE → FINDINGS → VERIFICATION → REPORT → DONE`

Each step is gated (`ResearchLabEngine.advance` fails closed):

- QUESTION → PLAN: question must be non-empty.
- PLAN → SOURCES: a written research plan (`planSummary`) is required.
- SOURCES → EVIDENCE: at least one source collected.
- EVIDENCE → FINDINGS: at least one evidence item extracted.
- FINDINGS → VERIFICATION: at least one claim written.
- VERIFICATION → REPORT: claim integrity must pass (see below).
- REPORT → DONE: report must actually be generated.

## Honest labels

Every claim carries one label: `VERIFIED`, `UNVERIFIED`, `HYPOTHESIS`,
`AI_SUGGESTION`, or `MISSING_EVIDENCE`. Hypotheses are stored separately and
labelled as hypotheses. A claim is never silently upgraded.

## Source credibility scoring

`CredibilityScorer.score(source, nowMs)` returns 0..1 from real signals only:
source kind (peer-reviewed > primary > official docs > news > blog > forum >
unknown), named author, a real URL, actual retrieval, and recency. An
unknown publication date earns no recency credit — it is never guessed.
Bands: HIGH ≥ 0.75, MEDIUM ≥ 0.45, LOW below that.

## Evidence comparison

`compareEvidence` counts supporting evidence and distinct sources and
averages credibility. It suggests `VERIFIED` only with ≥2 distinct sources
and average credibility ≥ 0.70; no evidence suggests `MISSING_EVIDENCE`.
A single weak source can never make a claim "verified".

## Citations — real only

`citationFor(source)` returns text **only** when the source has a real URL
and a retrieval timestamp (i.e. it was actually fetched/read). Otherwise it
returns `null`. A fabricated citation is never generated. Reports list
"none — no retrieved sources (nothing fabricated)" when there are none.

## Claim integrity

`validateClaims` flags: VERIFIED claims with no evidence, claims referencing
missing evidence, and evidence referencing missing sources. The VERIFICATION
stage cannot pass while any problem exists.

## Limits

- This package does not fetch the web by itself; without a configured
  provider/browser route, sources cannot be collected and the workflow
  honestly stops at the SOURCES gate.
- Credibility is a heuristic score, not a truth guarantee. Labels stay
  visible in reports so the user can judge.
