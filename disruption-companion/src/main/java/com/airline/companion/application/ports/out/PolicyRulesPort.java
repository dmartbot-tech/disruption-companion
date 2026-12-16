package com.airline.companion.application.ports.out;

import com.airline.companion.domain.model.PolicyRule;
import java.util.List;

public interface PolicyRulesPort {
    List<PolicyRule> getPolicyRules(String disruptionType);
}
