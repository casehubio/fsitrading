# Voice-Activated Agent Interaction — Cross-Platform Design

**Issue:** casehubio/fsitrading#82
**Branch:** issue-082-voice-trading-reflex-playbook
**Scope:** Platform-wide voice/avatar/interception capability; fsitrading as first consumer
**Date:** 2026-12-28

## Overview

Design a composable, platform-wide voice interaction capability for CaseHub agents.
A trader at 3 AM, woken by an SLA breach alert, says "handle the flash crash" and the
system resolves the intent, gates it through governance, and fires the playbook — all
without opening a laptop. The same infrastructure serves every CaseHub application:
life (household management), clinical, AML, trading.

The design spans seven repos. Each change lands in the repo that owns that concern,
pushed upstream as far as possible while respecting repo boundaries.

## Motivation

The platform already provides the building blocks:
- **Platform** (platform-api, intent-normaliser): `IntentNormaliser`, `ReflexEvaluator`, `ReflexChatModel`, `CalibrationStore`, `ToolMappingRegistry`
- **Agency** (speech-ws, speech-api): `SpeechWebSocket`, `SpeechSession`, `AvatarCognition`, `TurnExecutor`
- **Qhorus**: `GovernanceActDetector`, `DispatchAdvisory`
- **Connectors** (voice-spi, voice-sherpa): STT/TTS SPI + native implementation
- **Engine** (yaml-cbr): `StepFileCallableDispatcher` (`casehub:step-file`)
- **Mosaic**: Avatar frontend (WebSocket audio, SSE events, 2D talking head)
- **Pages**: Tutorial catalog, playbook controller, step action catalog

What is missing:
1. **Composable interception** — no generalised pipeline between input and agent execution. Life hardcodes governance → reflex → execution in a single class.
2. **Speech ↔ interception integration** — agency's speech pipeline goes straight to the LLM. No interception point.
3. **Voice briefing** — no system-initiated speech pattern. Agents can't proactively speak to users.
4. **Playbook catalogue** — tutorials have a browsable catalogue; operational playbooks don't.
5. **Avatar visualisation** — locked to a 2D talking head. No minimal/voice-only options.

## 1. Composable Agent Interceptor Chain

**Repo:** agency-core
**Module:** `io.casehub.agency.interception`

### SPI

```java
public interface AgentInterceptor {
    InterceptResult intercept(InterceptContext ctx);
    int priority();
}
```

The chain runs interceptors in priority order (lower = earlier). First `Execute`, `Gate`, or `Reject` terminates the chain — no subsequent interceptors run. `Advise` results are collected from interceptors that evaluate before the terminal result, then the chain continues. `PassThrough` continues to the next interceptor. If all pass through, input reaches normal agent processing (LLM, tool use, etc.).

### InterceptResult

```java
public sealed interface InterceptResult {
    record Execute(ToolCall call, Map<String, Object> evidence)
        implements InterceptResult {}
    record Gate(GateType type, String reason, Map<String, Object> evidence)
        implements InterceptResult {}
    record Reject(String reason, Map<String, Object> evidence)
        implements InterceptResult {}
    record Advise(DispatchAdvisory advisory)
        implements InterceptResult {}
    record PassThrough()
        implements InterceptResult {}
}

public enum GateType { CONFIRMATION, ESCALATION, DUAL_APPROVAL }
```

### InterceptContext

```java
public record InterceptContext(
    String text,
    String principalId,
    List<String> namespaces,
    Map<String, Object> metadata
) {}
```

Metadata carries modality-specific context: speaker confidence from diarization, conversation history references, etc.

### InterceptorChain

```java
public class InterceptorChain {
    private final List<AgentInterceptor> interceptors; // sorted by priority

    public ChainResult evaluate(InterceptContext ctx) { ... }
}

public record ChainResult(
    InterceptResult terminal,       // Execute, Gate, or null (all passed through)
    List<DispatchAdvisory> advisories  // all Advise results collected
) {}
```

### Standard Interceptors

| Interceptor | Priority | Repo | Wraps |
|-------------|----------|------|-------|
| `GovernanceInterceptor` | 50 | agency | `GovernanceActDetector` (qhorus) |
| `ReflexInterceptor` | 100 | agency | `ReflexEvaluator` (platform) |

Governance runs first at priority 50, returning `Advise` for audit logging on all
commands. It returns `Gate` or `Reject` only for suspicious or prohibited acts.
Reflex at priority 100 then fast-paths known commands via `Execute`. This ensures
every command — including reflex-matched ones — has a governance audit trail.

Both standard interceptors live in agency (not platform/qhorus) to avoid inverting
the dependency direction. Agency already depends on both platform and qhorus.
Apps register additional interceptors at any priority.

### CDI Integration

**Repo:** agency (CDI module)

Auto-discovers `@ApplicationScoped` beans implementing `AgentInterceptor`. Assembles
`InterceptorChain` sorted by priority. Injected into `SpeechSession` and any other
agent entry point.

## 2. Speech ↔ Interceptor Integration

**Repo:** agency speech-ws

### Modified Turn Flow

Current: `audio → STT → TurnExecutor (LLM) → TTS → audio`

New: `audio → STT → InterceptorChain → [Execute|Gate|PassThrough] → response → TTS → audio`

```
Audio in → STT → text
  → InterceptorChain.evaluate(text, context)
    → Execute:
        Run tool directly (no LLM call)
        Synthesize response from tool result
        TTS → audio out
    → Gate:
        Synthesize confirmation/escalation prompt
        TTS → audio out
        Await response (enters confirmation sub-turn)
        On confirm: register temporary reflex intent, await "yes"/"no"
    → PassThrough (all interceptors):
        TurnExecutor (LLM call) → TTS → audio out
```

### SpeechSession Changes

`SpeechSession` gains an optional `InterceptorChain` dependency. When present,
evaluate before `TurnExecutor`. When absent, existing behaviour is unchanged.

`Gate` results map to the existing confirmation flow. The `ConfirmationRequired`
event type (currently Life-specific in `AvatarEvent`) generalises into agency's
speech event model.

## 3. Voice Briefing — System-Initiated Speech

**Repo:** agency speech-api (SPI), agency speech-ws (delivery)

### SPI

```java
public interface VoiceBriefingProvider {
    boolean handles(CloudEvent event);
    BriefingContent assemble(CloudEvent event, BriefingContext ctx);
}

public record BriefingContent(
    String spokenText,
    BriefingPriority priority,
    Optional<ActionPrompt> prompt
) {}

public enum BriefingPriority { INTERRUPT, QUEUE }

public record ActionPrompt(
    String promptText,              // "Shall I run the flash crash playbook?"
    String confirmIntentName,       // temporary reflex intent for "yes"
    Map<String, Object> toolArgs,   // args for the tool call on confirmation
    Duration ttl                    // expiry for the temporary intent (default 60s)
) {}
```

### Delivery

When a CloudEvent arrives and matches a registered `VoiceBriefingProvider`:

1. Find active voice sessions for the target principal
2. Assemble `BriefingContent` via the provider
3. If `INTERRUPT`: break current turn, deliver immediately
4. If `QUEUE`: wait for current turn to complete, then deliver
5. If `ActionPrompt` present: register a temporary reflex intent with TTL (default 60s) so "yes" / "run it" / "do it" resolves immediately without LLM. `SpeechSession` cleans up expired intents automatically.
6. If multiple INTERRUPT events fire simultaneously: deliver in descending severity order. Consider composite briefing when events are related (e.g., "Flash crash on AAPL AND SLA breach — two incidents need attention").
7. If no active voice session: fall back to notification (existing push notification path)

### fsitrading Providers

| Event | Briefing | Action Prompt |
|-------|----------|--------------|
| Flash crash detected | Severity, instrument, drop %, exposure, positions at risk | "Shall I run the flash crash response playbook?" |
| SLA breach | Breach type, time remaining, affected instruments | "Shall I escalate to the risk desk?" |
| Risk limit approached | Current utilisation %, threshold, contributing positions | "Shall I halt new orders?" |
| Overnight gap | Gap size, direction, pre-market conditions | "Shall I run the overnight incident playbook?" |
| Regime shift | New regime, affected strategies, recommended adjustment | "Shall I run the regime shift playbook?" |

## 4. Playbook Catalogue

**Repo:** pages (UI), platform (metadata SPI)

### Platform: Playbook Metadata SPI

```java
public interface PlaybookMetadataProvider {
    List<PlaybookDescriptor> availablePlaybooks();
}

public record PlaybookDescriptor(
    String name,
    String description,
    String caseType,
    TriggerType triggerType,        // VOICE, EVENT, SCHEDULE, MANUAL
    List<String> voiceCommands,     // example voice commands
    List<PlaybookParameter> parameters,
    Optional<ActiveInstance> activeInstance
) {}

public record PlaybookParameter(
    String name,
    String type,
    boolean required,
    Optional<String> defaultValue
) {}

public record ActiveInstance(
    String state,
    Instant startedAt,
    String triggeredBy
) {}
```

Apps implement `PlaybookMetadataProvider` and register as CDI beans. Platform
exposes a REST endpoint that aggregates all providers. Pages consumes it.

### Pages: `<pages-playbook-catalog>`

Generalise existing `<pages-tutorial-catalog>`:

- **Tiles and list views** with search and category drill-down
- **Categories:** tutorials, operational playbooks, scheduled evaluations
- **Badges:** trigger type (voice/event/schedule/manual), status (idle/active/completed)
- **Voice commands:** shown on each entry so users know what to say
- **Active instance indicator:** running playbooks show state machine position and progress
- **History:** last run timestamp, outcome, duration
- **Run button:** manual trigger for manual-trigger playbooks (goes through interception chain — governance applies)

Tutorials remain as a category within the unified catalogue. No separate component needed.

## 5. Avatar Visualisation Pluggability

**Repo:** mosaic

### `<casehub-avatar-shell>`

Container component that:
- Connects to agency's speech WebSocket for audio I/O
- Receives phoneme timing / audio amplitude data
- Delegates rendering to a pluggable visualisation component
- Emits `AvatarMessage` events regardless of visualisation choice

### Pre-built Visualisations

| Component | Style | Audio Input |
|-----------|-------|-------------|
| `<avatar-voice-only>` | Mic-active dot, no visual persona | Minimal — on/off state |
| `<avatar-kit-bars>` | KITT-style horizontal scanner bars that expand with speech | Amplitude envelope |
| `<avatar-pulse>` | HAL-style pulsating light/ring | Amplitude envelope |
| `<avatar-waveform>` | Live audio waveform | Raw waveform samples |
| `<avatar-2d>` | Existing talking head (chibi, mythic, neon, simpsons) | Phoneme/viseme timing |

### Configuration

Apps set a default visualisation via configuration. Users switch at runtime via a
selector in the avatar shell. The shell persists the user's choice per-session.

Downstream consumers (transcript panel, action card container, confirmation prompts)
are independent of the visualisation — they consume `AvatarMessage` events from the
shell, not from the visualisation component.

### Refactoring

Existing `<casehub-avatar>` in mosaic refactors into `<casehub-avatar-shell>` +
`<avatar-2d>`. The 2D talking head becomes one pluggable option. `<casehub-avatar>`
is retained as a thin wrapper alias delegating to `<casehub-avatar-shell>`, deprecated
over one release cycle. No breaking change to existing consumers.

## 6. fsitrading Adoption — First Consumer

### Dependencies

Add to `casehub-fsitrading` app module:
- `casehub-agency-speech-ws` (speech pipeline + interceptor integration)
- `casehub-platform-intent-normaliser` (already a transitive dependency via platform)

### Trading Intent Registration

CDI bean implementing intent registration on startup:

**Namespace:** `"fsitrading"`

**Playbook trigger intents:**

| Intent | Playbook | Example phrases |
|--------|----------|-----------------|
| `trigger-flash-crash-response` | `flash-crash-response.yaml` | "handle the flash crash", "execute flash crash protocol", "flash crash response" |
| `trigger-regime-shift` | `market-regime-shift.yaml` | "regime shift", "market regime change", "handle the regime change" |
| `trigger-risk-escalation` | `risk-escalation.yaml` | "risk escalation", "escalate risk", "trigger risk escalation" |
| `trigger-overnight-incident` | `overnight-incident.yaml` | "overnight incident", "handle overnight incident" |
| `trigger-strategy-evaluation` | `strategy-evaluation-cycle.yaml` | "evaluate strategies", "run strategy evaluation", "strategy check" |

**Routine operation intents:**

| Intent | Tool | Example phrases |
|--------|------|-----------------|
| `approve-order` | `OrderService.approve()` | "approve the pending order", "approve order", "approve it" |
| `show-positions` | `PositionResource.list()` | "show AAPL positions", "what's my exposure on AAPL", "positions" |
| `halt-orders` | `OrderSemaphoreService.halt()` | "halt new orders", "stop trading", "halt" |
| `resume-trading` | `OrderSemaphoreService.resume()` | "resume trading", "resume orders", "start trading again" |
| `check-risk` | `RiskAssessmentEngine.assess()` | "what's the current risk level", "risk check", "how's the risk" |

### Tool Mappings

Each intent maps to a tool via `ToolMappingRegistry`. Playbook trigger tools call
`casehub:step-file` with the playbook path. Routine operation tools call fsitrading's
existing services directly.

### Risk Interceptor

fsitrading registers a `TradingRiskInterceptor` (priority 150, between reflex and
governance) that uses `FsiRiskPolicyCompositeClassifier` to gate high-risk voice
commands. "Close all positions" resolves via reflex but the risk interceptor gates
it with `GateType.DUAL_APPROVAL` based on the existing three-tier risk policy from
issue #81.

### Voice Briefing Providers

Five `VoiceBriefingProvider` implementations, one per trading event type (see §3
table). Each assembles spoken briefing text from event payload + current position /
portfolio state via existing query services.

### Per-Trader Calibration

Auto-calibration via platform's `CalibrationStore` as default. Uncalibrated
principals default to `CONFIRM` band for all intents — never `AUTO_EXECUTE` —
until at least 10 confirmed actions seed the calibration store. Optional training
mode: a "Voice Command Training" playbook in the catalogue that runs against
`ScenarioRunner` in simulation mode. Training results seed the `CalibrationStore`
with pre-calibrated thresholds before the trader goes live.

### Ops Centre Integration

Existing playbook viewer (right dock) and playbook wizard (bottom dock) from issue
#80 remain unchanged. New additions:
- Avatar shell panel (new dock panel, default: `<avatar-voice-only>` or `<avatar-kit-bars>`)
- Playbook catalogue accessible via the existing playbook controller's Library view

## Repo Change Map

| Repo | Module / Package | Changes |
|------|-----------------|---------|
| **agency-core** | `io.casehub.agency.interception` | `AgentInterceptor`, `InterceptResult` (incl. `Reject`), `InterceptContext`, `InterceptorChain`, `ChainResult` |
| **agency-core** | `io.casehub.agency.interception.standard` | `ReflexInterceptor` (priority 100, wraps platform `ReflexEvaluator`), `GovernanceInterceptor` (priority 50, wraps qhorus `GovernanceActDetector`) |
| **agency speech-api** | `io.casehub.agency.speech` | `VoiceBriefingProvider`, `BriefingContent`, `BriefingPriority`, `ActionPrompt` (with TTL), `BriefingContext` |
| **agency speech-ws** | `io.casehub.agency.speech.ws` | `SpeechSession` interceptor integration, voice briefing delivery (with concurrent event ordering), generalised confirmation event, temporary intent TTL cleanup |
| **agency (CDI)** | `io.casehub.agency` | Auto-discovery of `AgentInterceptor` beans, `InterceptorChain` producer |
| **platform-api** | `io.casehub.platform.api.playbook` | `PlaybookMetadataProvider` SPI, `PlaybookDescriptor`, `PlaybookParameter`, `ActiveInstance` |
| **pages** | `pages-aria` | Generalise `<pages-tutorial-catalog>` → `<pages-playbook-catalog>` |
| **mosaic** | `packages/avatar` | `<casehub-avatar-shell>` + pluggable visualisations (kit-bars, pulse, waveform, voice-only) |
| **fsitrading** | `io.casehub.fsitrading.app.voice` | Intent registration, tool mappings, `TradingRiskInterceptor`, voice briefing providers |

## Implementation Order

1. **agency-core**: Interceptor chain SPI + standard interceptors (foundation — everything depends on this)
2. **agency speech-api**: Voice briefing SPI
4. **agency speech-ws**: SpeechSession integration with interceptor chain + briefing delivery
5. **platform-api**: PlaybookMetadataProvider SPI
6. **pages**: Playbook catalogue generalisation
7. **mosaic**: Avatar shell + visualisations
8. **fsitrading**: Trading intents, tools, briefing providers, Ops Centre integration

Steps 1-4 are the critical path. Steps 5-7 can proceed in parallel once the SPIs exist.
Step 8 depends on steps 1-4 for voice/reflex; steps 5-7 for catalogue and avatar UI.

## References

- platform-api `IntentNormaliser`, `IntentResolution`, `ConfidenceScore`, `ToolMapping`, `ToolMappingRegistry`
- platform intent-normaliser `ReflexEvaluator`, `ReflexChatModel`, `ReflexDecision`, `ReflexConfig`
- platform agent-api `AgentSession`, `AgentEvent`
- platform agent-session-core `ChatMemorySession`
- agency speech-ws `SpeechSession`, `SpeechWebSocket`, `TurnExecutor`
- agency speech-api `AvatarCognition`, `SpeechPromptAssembler`
- agency-core `ChannelAgentHandler`, `ChannelAgentDispatcher`, `CognitionAvatarAdapter`
- qhorus `GovernanceActDetector`, `DispatchAdvisory`, `GovernanceActMatch`
- connectors voice-spi `SpeechToText`, `TextToSpeech`, `StreamingSpeechToText`, `EndpointDetectionPolicy`
- engine yaml-cbr `StepFileCallableDispatcher` (`casehub:step-file`)
- pages pages-aria `<pages-tutorial-catalog>`, `<pages-playbook-controller>`, `<pages-action-catalog>`
- mosaic avatar `<casehub-avatar>`, `avatar-stream-controller`, `<casehub-speech>`
- life `LifeAvatarResource`, `LifeCognitiveAgentService`, `ReflexDispatcher`, `AvatarEvent`
- fsitrading playbooks: flash-crash-response, market-regime-shift, overnight-incident, risk-escalation, strategy-evaluation-cycle
- fsitrading issue #78 `OperationConfirmationProvider`, `@RequiresConfirmation`
- fsitrading issue #80 playbook viewer/wizard dock panels
- fsitrading issue #81 `FsiRiskPolicyCompositeClassifier`, three-tier risk policy, dual-approver gates
