package io.casehub.fsitrading.app.risk;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import io.casehub.agency.deliberation.normative.NormDecision;
import io.casehub.api.spi.ClassificationContext;
import io.casehub.api.spi.RiskDecision;
import io.casehub.worker.api.PlannedAction;
import jakarta.enterprise.context.ApplicationScoped;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;

@ApplicationScoped
public class FsiRiskPolicyRegistry {

    private static final Logger LOG = Logger.getLogger(FsiRiskPolicyRegistry.class);
    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());
    // Phase 1: hardcoded paths — classpath scanning is non-trivial under Quarkus native image.
    // See fsitrading#89 for live reload / dynamic discovery.
    private static final String[] DEFAULT_PATHS = {
            "risk-policies/global.yaml",
            "risk-policies/desks/equities.yaml",
            "risk-policies/strategies/momentum.yaml",
            "risk-policies/instruments/AAPL.yaml"
    };

    private final List<FsiRiskPolicy> policies;

    FsiRiskPolicyRegistry() {
        this(DEFAULT_PATHS);
    }

    FsiRiskPolicyRegistry(String... yamlPaths) {
        List<FsiRiskPolicy> loaded = new ArrayList<>();
        for (String path : yamlPaths) {
            try (InputStream is = getClass().getClassLoader().getResourceAsStream(path)) {
                if (is != null) {
                    loaded.add(YAML.readValue(is, FsiRiskPolicy.class));
                } else {
                    LOG.warnf("Risk policy file not found on classpath: %s", path);
                }
            } catch (IOException e) {
                LOG.errorf(e, "Failed to load risk policy from %s", path);
            }
        }
        this.policies = Collections.unmodifiableList(loaded);
    }

    public List<FsiRiskPolicy> policies() {
        return policies;
    }

    public List<NormDecision<RiskDecision>> evaluate(PlannedAction action, ClassificationContext context) {
        List<NormDecision<RiskDecision>> decisions = new ArrayList<>();
        Instant now = Instant.now();
        for (FsiRiskPolicy policy : policies) {
            for (FsiRiskPolicyRule rule : policy.rules()) {
                if (rule.match().matches(action)) {
                    RiskDecision decision = rule.decision().toRiskDecision();
                    decisions.add(new NormDecision<>(
                            policy.source(),
                            decision,
                            0,
                            policy.scope(),
                            now));
                }
            }
        }
        return decisions;
    }
}
