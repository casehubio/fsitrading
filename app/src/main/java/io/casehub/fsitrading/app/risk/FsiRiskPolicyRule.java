package io.casehub.fsitrading.app.risk;

public record FsiRiskPolicyRule(FsiRiskMatchCriteria match, FsiRiskDecisionSpec decision) {}
