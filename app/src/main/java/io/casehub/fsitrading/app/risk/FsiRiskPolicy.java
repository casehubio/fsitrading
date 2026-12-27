package io.casehub.fsitrading.app.risk;

import io.casehub.agency.deliberation.normative.NormSpecificity;

import java.util.List;

public record FsiRiskPolicy(NormSpecificity scope, String source, List<FsiRiskPolicyRule> rules) {}
