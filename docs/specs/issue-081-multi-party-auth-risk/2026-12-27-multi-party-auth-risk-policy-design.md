# Multi-Party Authorization + Risk Policy Resolution

**Issue:** casehubio/fsitrading#81
**Branch:** issue-081-multi-party-auth-risk
**Date:** 2026-12-27

## Summary

Four streams adopting platform capabilities for multi-party trade approval and layered risk policy resolution:

1. **Multi-party approval** — extend existing `GateRequired` with `QuorumConfig.unanimous(2)` for large trades, with per-approver audit trail
2. **Layered risk policies** — YAML policy files at four scopes (global, desk, strategy, instrument), resolved via `MostRestrictiveResolution`
3. **Trust-weighted CBR retrieval** — verify `cbrWeight = 0.3` in existing `ARENA_POLICY` delivers trust-weighted agent selection for `strategy-evaluation`
4. **CBR ensemble consensus** — surface ensemble data via REST endpoint in incident detail view

## Stream 1: Multi-Party Approval

### Design Choice: QuorumConfig over JudgmentProjection

The issue (#81) and roadmap (Epic 5) reference `JudgmentProjection` as the target API. After design evaluation, `QuorumConfig.unanimous(2)` within the existing `GateRequired`/WorkItem mechanism is the correct implementation. Rationale:

1. **Wrong abstraction layer.** `JudgmentProjection` is a Qhorus `ChannelProjection<JudgmentState>` — it projects DONE/DECLINE messages from agent-to-agent deliberation channels. Human risk officers and portfolio managers do not operate via Qhorus channels; they work through the WorkItem inbox UI. Using `JudgmentProjection` for human-approval would require building a Qhorus channel integration where none exists.

2. **Existing engine support.** `ActionGateWorkItemHandler` already has `createMultiInstance()` with `MultiInstanceConfig` support (quorum instances, required threshold, `onThresholdReached`). `QuorumConfig.unanimous(2)` is a direct, well-supported extension of the existing gate mechanism.

3. **SLA semantics.** `GateRequired.expiresIn` provides deadline-driven escalation built into the engine work adapter. `JudgmentProjection` has no equivalent expiry or escalation mechanism.

4. **Overnight scope.** The issue mentions `JudgmentProjection` primarily "for overnight position changes" — that case is deferred (see below). `JudgmentProjection` can be revisited for overnight gate implementation when exchange-hours detection is built.

A tracking issue will be filed to update the roadmap so this deviation is explicit. See Cross-Repo Actions.

### Three Approval Tiers

| Tier | Criteria | Gate |
|------|----------|------|
| Autonomous | `new-position` actions, closes below all thresholds | None |
| Single-approver | Notional > $1M OR volatility > 2σ from 30-day mean | `GateRequired` with `StaticSetStrategy.of("fsi-oncall")`, no quorum, PT15M expiry |
| Dual-approver | Portfolio ratio > 25% OR `full-liquidation` OR `counterparty-close` | `GateRequired` with `QuorumConfig.unanimous(2)`, `StaticSetStrategy.of("risk-officer", "portfolio-manager")`, PT30M expiry |

**Behavior change:** `full-liquidation` and `counterparty-close` are UPGRADED from Tier 1 (single-approver `fsi-oncall`, PT5M/PT15M expiry) to Tier 2 (dual-approver `{risk-officer, portfolio-manager}`, PT30M expiry). This is a wholesale replacement of the existing logic for these action types.

**Group name semantics:** `StaticSetStrategy.of("risk-officer", "portfolio-manager")` creates a set of WORK SYSTEM GROUP NAMES. `ActionGateWorkItemHandler` passes these as `candidateGroups` to `WorkItemCreateRequest`. The work system resolves group names to member lists at assignment time. This is the same convention used by the existing `StaticSetStrategy.of("fsi-oncall")` gate — `fsi-oncall` is a group name, not an individual actor ID.

**Pool assignment limitation (Phase 1):** `ActionGateWorkItemHandler` hardcodes the `"pool"` assignment strategy when constructing `MultiInstanceConfig` from `QuorumConfig`. With pool strategy, all work item instances share the combined candidate group set — both instances are visible to members of BOTH `risk-officer` and `portfolio-manager` groups. `allowSameAssignee = false` prevents the same person from claiming both instances, but does NOT prevent two members of the same group from claiming both.

This means "dual-approver" in Phase 1 provides: **any two distinct people from the combined risk-officer + portfolio-manager pool**, not role-partitioned approval (one risk officer AND one portfolio manager). This is a weaker guarantee than the regulatory ideal of independent functional review.

**Operational mitigation:** Ensure the `risk-officer` and `portfolio-manager` groups have non-overlapping membership. With disjoint groups and pool round-robin assignment, the work system will naturally assign across groups in practice. The per-approver audit trail (`GateApprovalLedgerEntry`) records which group each approver belongs to, enabling post-hoc compliance verification that both functional roles participated.

**Phase 2 fix:** An engine issue has been filed requesting configurable assignment strategy in `ActionGateWorkItemHandler` — either a `"per-group"` strategy that partitions instances across candidate groups, or support for `explicitAssignees` resolved from group membership at gate creation time. See Cross-Repo Actions.

Overnight position changes are deferred — detecting "overnight" requires Clock, exchange hours data, and session boundary definitions that don't exist in `FsiActionRiskClassifier` or its `ClassificationContext`. A gap issue has been filed (see Cross-Repo Actions). The epic closes partially without overnight detection — the quorum mechanism for large trades and high-impact actions is complete; overnight detection is a follow-on.

Tier overlap is handled by `MostRestrictiveResolution` in Stream 2 — when both Tier 1 and Tier 2 match, the dual-gate decision wins.

### Component 1: `FsiActionRiskClassifier` update

**Location:** `app/src/main/java/io/casehub/fsitrading/app/incident/FsiActionRiskClassifier.java`

**Changes:**
- Add Tier 1 criteria: notional value threshold ($1M), volatility threshold (2σ from 30-day mean)
- Move existing 25% portfolio threshold to Tier 2
- Upgrade `full-liquidation` from single-approver `fsi-oncall` PT5M to Tier 2 dual-approver `{risk-officer, portfolio-manager}` PT30M
- Upgrade `counterparty-close` from single-approver `fsi-oncall` PT15M to Tier 2 dual-approver `{risk-officer, portfolio-manager}` PT30M
- Add `QuorumConfig.unanimous(2)` to Tier 2 gate responses with `StaticSetStrategy.of("risk-officer", "portfolio-manager")`
- Remove `@RiskClassifier` annotation — the composite classifier (Stream 2) becomes the single engine-visible classifier
- Becomes package-private, injected directly into `FsiRiskPolicyCompositeClassifier`

**Dependencies:** `PlannedAction.parameters()` must carry `notionalValue` (double) and `volatilitySigma` (double). The arena pipeline's risk assessment step (`FsiRiskAssessor`) already computes these values and stores them in `ArenaContext`. The step that creates the `PlannedAction` must propagate them into `parameters()`. If `ClassificationContext` gains a typed accessor in a future engine release, migrate to that.

### Component 1a: `FsiComplianceService` fix

**Location:** `app/src/main/java/io/casehub/fsitrading/app/compliance/FsiComplianceService.java`

`evaluateRts6KillSwitch()` currently checks:
```java
boolean classifierExists = classExists("io.casehub.fsitrading.app.arena.FsiActionRiskClassifier");
```

This is a pre-existing bug — the class has always been at `io.casehub.fsitrading.app.incident.FsiActionRiskClassifier` (not `arena`), so the check always returns `GAP`. Two fixes required as part of this spec:

1. Fix the wrong package reference (`arena` → `incident`) for the pre-existing state
2. After `FsiActionRiskClassifier` loses `@RiskClassifier` and `FsiRiskPolicyCompositeClassifier` becomes the CDI-visible classifier, update the check to:
```java
boolean classifierExists = classExists("io.casehub.fsitrading.app.risk.FsiRiskPolicyCompositeClassifier");
```

This is a mandatory companion change — without it, the MiFID II RTS 6 kill-switch compliance check reports `GAP` even after full implementation.

### Component 2: `GateApprovalLedgerEntry`

**Location:** `app/src/main/java/io/casehub/fsitrading/app/compliance/GateApprovalLedgerEntry.java`

**Extends:** `JpaLedgerEntry`

**Fields:**
- `approverActorId` — who approved/rejected
- `approverGroup` — which candidate group the approver belongs to (for post-hoc role-separation verification). **Phase 1:** nullable — `ActionGateApprovedEvent` does not carry group membership (confirmed: event fields are `caseId`, `tenancyId`, `gateId`, `workItemResolution`, `approvedBy`, `resolutionTypeName`). A companion engine issue has been filed requesting `resolvedCandidateGroup` on `ActionGateApprovedEvent`. Until that lands, `approverGroup` is null and post-hoc role-separation verification requires an out-of-band group membership query against the `approvedBy` actor ID.
- `approverTimestamp` — when
- `decision` — APPROVED or REJECTED
- `gateId` — correlates with the gate WorkItem

**Migration:** `V2104__gate_approval_ledger_entry.sql` under `app/src/main/resources/db/fsitrading-ledger/migration/`.

**Writer:** CDI observer on `ActionGateApprovedEvent` (`io.casehub.engine.common.internal.event.ActionGateApprovedEvent`). Each individual WorkItem completion fires this event; the observer writes one ledger entry per approver. This satisfies MiFID II Art.17 individual attribution.

**SPI boundary note:** `ActionGateApprovedEvent` is in `io.casehub.engine.common.internal.event` — not public API. File an engine issue requesting either:
- (a) Promote `ActionGateApprovedEvent` to `io.casehub.api.spi.event`
- (b) Enrich `ActionGateApprovedHandler.writeResolutionEventLog()` to include `approvedBy` in EventLog metadata

Option (b) preferred — keeps the event internal while making data queryable via the public EventLog API. Until resolved, use the internal event type with a TODO marking the dependency.

### Component 3: `QuorumReachedLedgerEntry`

**Location:** `app/src/main/java/io/casehub/fsitrading/app/compliance/QuorumReachedLedgerEntry.java`

**Extends:** `JpaLedgerEntry`

**Fields:**
- `gateId` — correlates with the gate WorkItem
- `requiredApprovers` — from QuorumConfig
- `actualApprovers` — count of approvals received
- `outcome` — APPROVED (quorum met) or EXPIRED (quorum not met within deadline)

**Writer:** CDI observer on `ActionGateApprovedEvent` (`io.casehub.engine.common.internal.event.ActionGateApprovedEvent`) fired by `ActionGateCompletionApplier.applyGroupCompletion()` on `GroupStatus.COMPLETED`. The same event type is fired for individual completions (via `apply()`) and group-level quorum completions (via `applyGroupCompletion()`). The quorum entry observer must distinguish group completion from individual completion — currently no field differentiates them. This requires either (a) filtering on `approvedBy` being non-null with `resolutionTypeName` indicating a quorum, or (b) a dedicated engine event.

A cross-repo engine issue has been filed requesting `ActionGateQuorumReachedEvent` fired exclusively from `applyGroupCompletion()` on `COMPLETED`, separate from the individual-approval `ActionGateApprovedEvent`. Until that event exists, use `ActionGateApprovedEvent` with a TODO and document the disambiguation limitation. See Cross-Repo Actions.

**Migration:** `V2105__quorum_reached_ledger_entry.sql` under `app/src/main/resources/db/fsitrading-ledger/migration/`. (Existing ledger migrations: V2100–V2103 in use; V2104 is `GateApprovalLedgerEntry` above.)

## Stream 2: Layered Risk Policies

### Resolution Semantics: EXCLUSIVE

`MostRestrictiveResolution` is EXCLUSIVE: it picks the SINGLE most restrictive gate from all matching decisions. When global, desk, strategy, and instrument policies all fire for the same trade, only the most restrictive gate applies. The other gates do NOT also require satisfaction.

This is the correct regulatory interpretation for MiFID II Art.17: the regulation requires that a high-risk algorithmic trading action is gated by an appropriate authorization. It does not require simultaneous multi-level approval from every policy layer — that would create operational impossibility (a single trade requiring approval from both desk risk AND instrument-specific AND strategy-level groups simultaneously). The most restrictive gate represents the highest authorization level applicable, satisfying the regulatory intent.

If additive (ALL gates must pass) semantics is ever required for a specific action type, that must be a DIFFERENT resolution strategy applied to that action's decisions. The current design does not support additive resolution, by design.

### YAML Policy Format

fsitrading-local spec — does NOT use `ConflictResolutionSpec` from `agentic-yaml`. Plain string discriminators and enum values, deserialized by fsitrading-owned Jackson types. YAML parsing uses the `casehub-platform-yaml-jackson` dependency already in `app/pom.xml` — no new dependency required.

YAML files are located under `app/src/main/resources/risk-policies/` with subdirectories per scope level.

**Separation of concerns:** Action-type-based classification (`full-liquidation`, `counterparty-close`, `new-position`) is handled exclusively by the Java classifier (`FsiActionRiskClassifier`). YAML policies provide EXTENSION — scope-level overrides for metric thresholds (portfolio ratio, notional, volatility) that the Java classifier does not cover, or scope-narrowing of thresholds the Java classifier defines globally. YAML policies must NOT redefine action-type rules already handled by the Java classifier — doing so creates `MostRestrictiveResolution` conflicts where the YAML version silently overrides the Java version.

```yaml
# app/src/main/resources/risk-policies/global.yaml
scope: UNIVERSAL
source: "global-risk-policy"
rules:
  - match: { notional-above: 5000000 }
    decision:
      type: gate-required
      reason: "Global: notional > $5M requires senior risk review"
      candidate-groups: ["senior-risk"]
      expires-in: PT30M
      quorum: { instances: 2, required: 2 }

# app/src/main/resources/risk-policies/desks/equities.yaml
scope: DOMAIN
source: "equities-desk-policy"
rules:
  - match: { portfolio-ratio-above: 0.15 }
    decision:
      type: gate-required
      reason: "Equities desk: close > 15% portfolio"
      candidate-groups: ["equities-risk"]
      expires-in: PT15M

# app/src/main/resources/risk-policies/strategies/momentum.yaml
scope: CASE_TYPE
source: "momentum-strategy-policy"
rules:
  - match: { volatility-sigma-above: 1.5 }
    decision:
      type: gate-required
      reason: "Momentum strategy: high volatility gate"
      candidate-groups: ["strategy-risk"]
      expires-in: PT10M

# app/src/main/resources/risk-policies/instruments/AAPL.yaml
scope: INSTANCE
source: "AAPL-instrument-policy"
rules:
  - match: { notional-above: 500000 }
    decision:
      type: gate-required
      reason: "AAPL: notional > $500K requires desk head"
      candidate-groups: ["equities-desk-head"]
      expires-in: PT30M
```

### NormSpecificity Mapping

| Level | NormSpecificity | Example |
|-------|----------------|---------|
| Global | UNIVERSAL | Max portfolio ratio, liquidation rules |
| Desk | DOMAIN | Equities desk stricter than fixed income |
| Strategy | CASE_TYPE | Momentum agents have different risk profile |
| Instrument | INSTANCE | AAPL-specific notional thresholds |

### Component 4: `FsiRiskPolicy` and `FsiRiskPolicyRule`

**Location:** `app/src/main/java/io/casehub/fsitrading/app/risk/`

**`FsiRiskPolicy`** — Record: `scope` (NormSpecificity), `source` (String), `rules` (List<FsiRiskPolicyRule>).

Note: no `priority` field. `MostRestrictiveResolution` does not consult `NormDecision.priority()` — it compares gate restrictions directly (quorum, candidate set size, expiry). A dead `priority` field would be misleading, especially since the natural specificity ordering (global < desk < strategy < instrument) is already captured by `NormSpecificity` passed to `NormDecision`. Removed.

**`FsiRiskPolicyRule`** — Record: `match` (FsiRiskMatchCriteria), `decision` (FsiRiskDecisionSpec).

**`FsiRiskMatchCriteria`** — Record with optional fields: `actionType` (String), `portfolioRatioAbove` (Double), `notionalAbove` (Double), `volatilitySigmaAbove` (Double). A rule matches when ALL non-null criteria are satisfied (conjunction).

**`FsiRiskDecisionSpec`** — Intermediate YAML-to-domain mapping record. This is necessary because `RiskDecision` uses `@JsonTypeInfo(property = "@type")` as its discriminator and `CandidateSetStrategy` is a polymorphic interface — neither is compatible with the YAML format's plain string discriminators and list-of-strings candidate groups.

Record fields (kebab-case Jackson property names matching the YAML format):
- `type` (String) — `"gate-required"` or `"autonomous"`
- `reason` (String) — gate reason text
- `candidateGroups` (List<String>, JSON property `candidate-groups`) — group names
- `expiresIn` (String, JSON property `expires-in`) — ISO 8601 duration
- `quorum` (FsiQuorumSpec, nullable) — `{instances, required}`

**`FsiQuorumSpec`** — Record: `instances` (int), `required` (int).

**Mapping method:** `FsiRiskDecisionSpec.toRiskDecision()` → constructs `RiskDecision.GateRequired` from the spec fields:
- `candidateGroups` list → `StaticSetStrategy.of(Set.copyOf(candidateGroups))`
- `expiresIn` string → `Duration.parse(expiresIn)`
- `quorum` → `new QuorumConfig(quorum.instances(), quorum.required(), null, false)`
- `type = "autonomous"` → `new RiskDecision.Autonomous()`

This keeps the YAML format clean (plain strings, no `@type` discriminators) while producing the correct platform `RiskDecision` at load time.

### Component 5: `FsiRiskPolicyRegistry`

**Location:** `app/src/main/java/io/casehub/fsitrading/app/risk/FsiRiskPolicyRegistry.java`

**CDI:** `@ApplicationScoped`

**Phase 1 scope:** Policies are loaded at startup from classpath. This is intentional for Phase 1 — static policies give a simple, testable baseline. Live reload (database-backed policies, watched filesystem, admin REST endpoint) is deferred. A gap issue has been filed (see Cross-Repo Actions).

**Behavior:**
1. At startup, loads YAML files from `classpath:risk-policies/` (recursive scan of `app/src/main/resources/risk-policies/`)
2. Deserializes each into `FsiRiskPolicy` using the `casehub-platform-yaml-jackson` `ObjectMapper` (already a dependency — no new Maven dependency required)
3. Indexes policies by scope level

**Method:** `List<NormDecision<RiskDecision>> evaluate(PlannedAction, ClassificationContext)`
1. Iterates all loaded policies
2. For each policy, evaluates every rule against the action
3. For each matching rule, wraps the decision in `NormDecision<RiskDecision>` with the policy's `source`, `specificity`, `Instant.now()` as `establishedAt`, and priority hardcoded to 0 (unused by `MostRestrictiveResolution`)
4. Returns all matching decisions (resolution happens in the composite)

### Component 6: `FsiRiskPolicyCompositeClassifier`

**Location:** `app/src/main/java/io/casehub/fsitrading/app/risk/FsiRiskPolicyCompositeClassifier.java`

**CDI:** `@ApplicationScoped @RiskClassifier`

**The single `ActionRiskClassifier` the engine sees.**

**Dependencies (injected):**
- `FsiActionRiskClassifier` — Java-defined Tier 1/2 rules (demoted from `@RiskClassifier`)
- `FsiRiskPolicyRegistry` — YAML-defined scope policies

**`classify(PlannedAction, ClassificationContext)` method:**
1. Call `FsiActionRiskClassifier.classify()` → wrap result as `NormDecision` with source `"fsi-action-classifier"`, priority 0, specificity UNIVERSAL
2. Call `FsiRiskPolicyRegistry.evaluate()` → get list of `NormDecision<RiskDecision>`
3. Combine all decisions into one list
4. If only one non-Autonomous decision, return `normDecision.decision()` directly
5. If multiple `GateRequired` decisions, resolve with `MostRestrictiveResolution.resolve()` → return `resolution.winner().decision()` to extract the `RiskDecision` from the `NormResolution` wrapper
6. If all Autonomous, return `Autonomous`

## Stream 3: Trust-Weighted CBR Retrieval

No new components. Verification task.

**What `cbrWeight` actually controls:** `TrustRoutingPolicy.cbrWeight` (from `io.casehub.api.spi.routing.TrustRoutingPolicy`) is NOT a retrieval similarity weight. It is the weight of the CBR similarity BONUS vs trust blend in the agent SELECTION decision: `cbrWeight = 0.3` means 30% of the selection score comes from CBR plan-trace similarity, 70% from agent trust score. It influences which agent is selected for a capability, not which past cases are retrieved.

**Current state:** `FsiTrustRoutingPolicyProvider.ARENA_POLICY` already sets `cbrWeight = 0.3` for the `strategy-evaluation` capability (9th constructor parameter, confirmed in source). For all other capabilities, `TrustRoutingPolicy.DEFAULT` with `cbrWeight = 0.0` is returned.

**Stream 3 scope:** Verify that the existing `cbrWeight = 0.3` configuration in `ARENA_POLICY` delivers the intended behavior — when agent routing runs for `strategy-evaluation`, agents with matching plan traces score higher. No code change is needed if this is already active.

If additional capabilities in the trading case flow need trust-weighted agent selection, extend `FsiTrustRoutingPolicyProvider.forCapability()` to return an appropriate policy for those capabilities. This is out of scope for this spec unless analysis shows a gap.

**How it integrates with FsiPlanAdapter:** `FsiPlanAdapter` substitutes agents below trust threshold 0.4 during adaptation. `cbrWeight` in `ARENA_POLICY` influences selection toward agents whose past plans match — these should be the same high-trust agents that survive `FsiPlanAdapter` adaptation. The two mechanisms are complementary at different stages (selection vs adaptation), and both are already active.

**Verification:** With `ARENA_POLICY.cbrWeight = 0.3`, confirm that in a test with two qualified agents at similar trust level but where one has a matching plan trace, the agent with the matching trace ranks higher in `strategy-evaluation` routing. This is a verification of existing behavior, not new functionality.

## Stream 4: CBR Ensemble Consensus

### Component 7: `CbrEnsembleResource`

**Location:** `app/src/main/java/io/casehub/fsitrading/app/cbr/CbrEnsembleResource.java`

**REST API:**

```
GET /api/incidents/{id}/cbr-ensemble
→ EnsembleConsensusResponse
```

**Response shape:**

```json
{
  "consensusScope": "STEP_LEVEL",
  "ensembleConfidence": 0.85,
  "inputPlanCount": 4,
  "steps": [
    {
      "bindingName": "volatility-hedge",
      "capabilityName": "risk-mitigation",
      "occurrenceCount": 3,
      "totalPlans": 4,
      "agreementLevel": "CONSENSUS",
      "outcomeDistribution": {
        "SUCCESS": 3,
        "PARTIAL": 0,
        "FAILURE": 0
      },
      "workerDistribution": {
        "overnight-risk-agent": 2,
        "portfolio-rebalance-agent": 1
      }
    }
  ]
}
```

**Behavior:**
1. Retrieves the case instance for the incident
2. Gets the cached `CbrRetrievalResult` from the case context
3. If `EnsembleConsensus` is present, maps to `EnsembleConsensusResponse`
4. If absent (fewer than 2 similar incidents), returns 204 No Content

### Component 8: `EnsembleConsensusResponse`

**Location:** `app/src/main/java/io/casehub/fsitrading/app/cbr/EnsembleConsensusResponse.java`

DTO record mapping `EnsembleConsensus` and `StepConsensusEntry` to REST-serializable form.

## Testing

| Component | Test type | Verifies |
|-----------|-----------|----------|
| `FsiActionRiskClassifier` | Unit | Three-tier classification with notional/volatility/portfolio thresholds |
| `GateApprovalLedgerEntry` | Unit | Ledger entry creation with per-approver fields, `domainContentBytes()` for Merkle chain |
| `QuorumReachedLedgerEntry` | Unit | Aggregate quorum outcome recording |
| `FsiRiskPolicyRule` | Unit | Match criteria conjunction — all non-null fields must match |
| `FsiRiskPolicyRegistry` | Unit | YAML loading, policy evaluation, `NormDecision` wrapping |
| `FsiRiskPolicyCompositeClassifier` | Unit | Aggregation and `MostRestrictiveResolution` — single decision, multiple decisions, all autonomous |
| `FsiRiskPolicyCompositeClassifier` | Integration | Tier overlap: Tier 1 + Tier 2 both match → dual-gate wins |
| Trust-weighted retrieval | Integration | High-trust plan ranks above low-trust at equal similarity |
| `CbrEnsembleResource` | Unit | REST contract, 200 with ensemble, 204 without |
| YAML policy loading | Integration | Classpath scan finds all policy files, deserialization correct |

## Cross-Repo Actions

- File `casehubio/engine` issue: request `approvedBy` metadata in `ActionGateApprovedHandler.writeResolutionEventLog()` EventLog writes (preferred over promoting the internal event to public API)
- File `casehubio/engine` issue: request `ActionGateQuorumReachedEvent` fired exclusively from `ActionGateCompletionApplier.applyGroupCompletion()` on `GroupStatus.COMPLETED`, separate from `ActionGateApprovedEvent`, so `QuorumReachedLedgerEntry` can distinguish group-level quorum completion from individual approvals
- File `casehubio/fsitrading` issue: overnight position change detection — requires Clock, exchange hours data, and session boundary definitions; gate on those prerequisites existing in `FsiActionRiskClassifier` or `ClassificationContext`
- File `casehubio/fsitrading` issue: live reload for risk policies — `FsiRiskPolicyRegistry` Phase 1 loads from classpath at startup; Phase 2 needs database-backed policies or watched filesystem with hot reload for live trading environments
- File `casehubio/fsitrading` issue: update Epic 5 roadmap entry to reflect QuorumConfig choice over JudgmentProjection with explicit rationale (JudgmentProjection deferred to overnight change detection when exchange-hours infrastructure is available)
- File `casehubio/engine` issue: request configurable assignment strategy in `ActionGateWorkItemHandler` — currently hardcodes `"pool"` for `MultiInstanceConfig`, which prevents role-partitioned quorum (all instances visible to combined candidate pool). Needed: a `"per-group"` strategy that assigns one instance per candidate group, or support for `explicitAssignees` resolved from group membership at gate creation time
- File `casehubio/engine` issue: request `resolvedCandidateGroup` field on `ActionGateApprovedEvent` — the group the assignee was resolved from, so downstream observers can record per-approver group membership without querying the work-system identity model

## Dependencies

No new Maven dependencies required.

- `casehub-agency-core` is already in `app/pom.xml` (line 268). It provides the normative types: `NormDecision`, `NormSpecificity`, `NormResolution`, `MostRestrictiveResolution`, `ConflictResolutionStrategy`.
- `casehub-platform-yaml-jackson` is already in `app/pom.xml` (line 326). It provides the YAML 1.2 Jackson `ObjectMapper` factory for deserializing YAML policy files from classpath.

## References

- `FsiActionRiskClassifier.java:21` — current risk classification logic
- `RiskDecision.java:44` — `GateRequired` record with `QuorumConfig` field
- `QuorumConfigSpec.java` — YAML serialization for quorum
- `MostRestrictiveResolution.java` — agency-core normative resolution strategy
- `NormDecision.java` — normative decision wrapper with source/priority/specificity
- `NormSpecificity.java` — UNIVERSAL through INSTANCE enum
- `ConflictResolutionStrategy.java` — functional interface for resolution
- `CbrRetrievalService.java:252` — `retrieveForSelectionWithEnsemble()` method
- `CbrPlanEnsembleAnalyzer.java` — ensemble analysis SPI in neocortex memory-api
- `FsiPlanAdapter.java` — existing CBR plan adaptation with trust threshold
- `ActionGateCompletionApplier.java:43` — individual vs group completion events
- ARC42STORIES.MD §11 — safety quality metric (0 high-risk trades without approval)
- ARC42STORIES.MD §13 — high-risk trade definition (> $1M notional OR volatility > 2σ)
