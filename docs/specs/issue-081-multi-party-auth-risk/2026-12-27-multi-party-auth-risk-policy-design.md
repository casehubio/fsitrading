# Multi-Party Authorization + Risk Policy Resolution

**Issue:** casehubio/fsitrading#81
**Branch:** issue-081-multi-party-auth-risk
**Date:** 2026-12-27

## Summary

Four streams adopting platform capabilities for multi-party trade approval and layered risk policy resolution:

1. **Multi-party approval** — extend existing `GateRequired` with `QuorumConfig.unanimous(2)` for large trades, with per-approver audit trail
2. **Layered risk policies** — YAML policy files at four scopes (global, desk, strategy, instrument), resolved via `MostRestrictiveResolution`
3. **Trust-weighted CBR retrieval** — configure `cbrWeight` to blend agent trust into retrieval similarity
4. **CBR ensemble consensus** — surface ensemble data via REST endpoint in incident detail view

## Stream 1: Multi-Party Approval

### Three Approval Tiers

| Tier | Criteria | Gate |
|------|----------|------|
| Autonomous | `new-position` actions, closes below all thresholds | None |
| Single-approver | Notional > $1M OR volatility > 2σ from 30-day mean | `GateRequired` with `StaticSetStrategy.of("fsi-oncall")`, no quorum |
| Dual-approver | Portfolio ratio > 25% OR `full-liquidation` OR `counterparty-close` | `GateRequired` with `QuorumConfig.unanimous(2)`, `StaticSetStrategy.of("risk-officer", "portfolio-manager")` |

Overnight position changes are deferred — detecting "overnight" requires Clock, exchange hours data, and session boundary definitions that don't exist in `FsiActionRiskClassifier` or its `ClassificationContext`.

Tier overlap is handled by `MostRestrictiveResolution` in Stream 2 — when both Tier 1 and Tier 2 match, the dual-gate decision wins.

### Component 1: `FsiActionRiskClassifier` update

**Location:** `app/src/main/java/io/casehub/fsitrading/app/incident/FsiActionRiskClassifier.java`

**Changes:**
- Add Tier 1 criteria: notional value threshold ($1M), volatility threshold (2σ from 30-day mean)
- Move existing 25% portfolio threshold to Tier 2
- Add `QuorumConfig.unanimous(2)` to Tier 2 gate responses with `StaticSetStrategy.of("risk-officer", "portfolio-manager")`
- Remove `@RiskClassifier` annotation — the composite classifier (Stream 2) becomes the single engine-visible classifier
- Becomes package-private, injected directly into `FsiRiskPolicyCompositeClassifier`

**Dependencies:** `PlannedAction.parameters()` must carry `notionalValue` (double) and `volatilitySigma` (double). The arena pipeline's risk assessment step (`FsiRiskAssessor`) already computes these values and stores them in `ArenaContext`. The step that creates the `PlannedAction` must propagate them into `parameters()`. If `ClassificationContext` gains a typed accessor in a future engine release, migrate to that.

### Component 2: `GateApprovalLedgerEntry`

**Location:** `app/src/main/java/io/casehub/fsitrading/app/compliance/GateApprovalLedgerEntry.java`

**Extends:** `JpaLedgerEntry`

**Fields:**
- `approverActorId` — who approved/rejected
- `approverTimestamp` — when
- `decision` — APPROVED or REJECTED
- `gateId` — correlates with the gate WorkItem

**Writer:** CDI observer on `ActionGateApprovedEvent`. Each individual WorkItem completion fires this event; the observer writes one ledger entry per approver. This satisfies MiFID II Art.17 individual attribution.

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

**Writer:** CDI observer on the group quorum completion event from `ActionGateCompletionApplier.applyGroupCompletion()`.

## Stream 2: Layered Risk Policies

### YAML Policy Format

fsitrading-local spec — does NOT use `ConflictResolutionSpec` from `agentic-yaml`. Plain string discriminators and enum values, deserialized by fsitrading-owned Jackson types.

```yaml
# resources/risk-policies/global.yaml
scope: UNIVERSAL
source: "global-risk-policy"
priority: 0
rules:
  - match: { action-type: "full-liquidation" }
    decision:
      type: gate-required
      reason: "Full liquidation requires approval"
      candidate-groups: ["fsi-oncall"]
      expires-in: PT5M
      quorum: { instances: 2, required: 2 }

# resources/risk-policies/desks/equities.yaml
scope: DOMAIN
source: "equities-desk-policy"
priority: 10
rules:
  - match: { portfolio-ratio-above: 0.15 }
    decision:
      type: gate-required
      reason: "Equities desk: close > 15% portfolio"
      candidate-groups: ["equities-risk"]
      expires-in: PT15M

# resources/risk-policies/strategies/momentum.yaml
scope: CASE_TYPE
source: "momentum-strategy-policy"
priority: 20
rules:
  - match: { volatility-sigma-above: 1.5 }
    decision:
      type: gate-required
      reason: "Momentum strategy: high volatility gate"
      candidate-groups: ["strategy-risk"]
      expires-in: PT10M

# resources/risk-policies/instruments/AAPL.yaml
scope: INSTANCE
source: "AAPL-instrument-policy"
priority: 40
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

**`FsiRiskPolicy`** — Record: `scope` (NormSpecificity), `source` (String), `priority` (int), `rules` (List<FsiRiskPolicyRule>).

**`FsiRiskPolicyRule`** — Record: `match` (FsiRiskMatchCriteria), `decision` (RiskDecision).

**`FsiRiskMatchCriteria`** — Record with optional fields: `actionType` (String), `portfolioRatioAbove` (Double), `notionalAbove` (Double), `volatilitySigmaAbove` (Double). A rule matches when ALL non-null criteria are satisfied (conjunction).

### Component 5: `FsiRiskPolicyRegistry`

**Location:** `app/src/main/java/io/casehub/fsitrading/app/risk/FsiRiskPolicyRegistry.java`

**CDI:** `@ApplicationScoped`

**Behavior:**
1. At startup, loads YAML files from `classpath:risk-policies/` (recursive scan)
2. Deserializes each into `FsiRiskPolicy` using Jackson
3. Indexes policies by scope level

**Method:** `List<NormDecision<RiskDecision>> evaluate(PlannedAction, ClassificationContext)`
1. Iterates all loaded policies
2. For each policy, evaluates every rule against the action
3. For each matching rule, wraps the decision in `NormDecision<RiskDecision>` with the policy's `source`, `priority`, `specificity`, and `Instant.now()` as `establishedAt`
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
4. If only one non-Autonomous decision, return it directly
5. If multiple `GateRequired` decisions, resolve with `MostRestrictiveResolution.resolve()` → return the winner
6. If all Autonomous, return `Autonomous`

## Stream 3: Trust-Weighted CBR Retrieval

Configuration change. No new components.

**What to configure:** Set `TrustRoutingPolicy.cbrWeight` to `0.3` in the trading case definition's CBR config. This means 30% of the retrieval similarity score comes from agent trust, 70% from feature similarity.

**How it works:**
- `CbrRetrievalService` already retrieves plans ranked by similarity
- With `cbrWeight > 0.0`, plans from high-trust agents rank higher than plans from low-trust agents at equal feature similarity
- `FsiPlanAdapter` already substitutes agents below trust threshold 0.4 during adaptation — trust weighting at retrieval is the complementary first layer

**Verification:** Test with two similar incidents resolved by agents at different trust levels. The high-trust plan should appear first in retrieval results.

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
      "agreementLevel": "HIGH",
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

## Dependencies

Add to `app/pom.xml`:

```xml
<dependency>
  <groupId>io.casehub</groupId>
  <artifactId>casehub-agency-core</artifactId>
  <version>${casehub.version}</version>
</dependency>
```

This brings in the normative types: `NormDecision`, `NormSpecificity`, `NormResolution`, `MostRestrictiveResolution`, `ConflictResolutionStrategy`. These are pure Java records with no CDI or framework dependency.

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
