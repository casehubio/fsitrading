package io.casehub.fsitrading.app.risk;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.casehub.api.spi.QuorumConfig;
import io.casehub.api.spi.RiskDecision;
import io.casehub.api.spi.routing.StaticSetStrategy;
import org.jspecify.annotations.Nullable;

import java.time.Duration;
import java.util.List;
import java.util.Set;

public record FsiRiskDecisionSpec(
        String type,
        @Nullable String reason,
        @JsonProperty("candidate-groups") @Nullable List<String> candidateGroups,
        @JsonProperty("expires-in") @Nullable String expiresIn,
        @Nullable FsiQuorumSpec quorum) {

    public RiskDecision toRiskDecision() {
        if ("autonomous".equals(type)) return new RiskDecision.Autonomous();
        return new RiskDecision.GateRequired(
                reason,
                false,
                candidateGroups != null ? StaticSetStrategy.of(Set.copyOf(candidateGroups)) : null,
                expiresIn != null ? Duration.parse(expiresIn) : null,
                "fsitrading",
                null,
                quorum != null ? new QuorumConfig(quorum.instances(), quorum.required(), null, false) : null);
    }
}
