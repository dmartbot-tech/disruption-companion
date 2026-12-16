package com.airline.companion.domain.guardrail;

import com.airline.companion.domain.model.RebookingOption;

import java.util.regex.Pattern;

/** Constructs and verifies the only permitted notification for the supplied facts. */
public class NotificationValidator {

    // Restrict interpolated values to identifiers, never free text or control characters.
    private static final Pattern POLICY_REF = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._/-]{0,127}");
    private static final Pattern GATE = Pattern.compile("[A-Za-z0-9][A-Za-z0-9-]{0,7}");

    public String safeTemplate(RebookingOption option, String gate, boolean rebooked) {
        if (option == null || option.policyRef() == null || option.policyRef().isBlank()
                || !POLICY_REF.matcher(option.policyRef()).matches()) {
            throw new IllegalArgumentException("A valid policy reference is required");
        }
        if (gate != null && !gate.isBlank() && !GATE.matcher(gate).matches()) {
            throw new IllegalArgumentException("Invalid gate identifier");
        }

        String status = rebooked ? "Rebooking confirmed." : "Rebooking under review.";
        String gateText = gate == null || gate.isBlank() ? "" : " Gate: " + gate + ".";
        return status + " Policy: " + option.policyRef() + "." + gateText;
    }

    public boolean isValid(String message, RebookingOption option, String gate, boolean rebooked) {
        try {
            return safeTemplate(option, gate, rebooked).equals(message);
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }
}