package com.airline.companion.application.ports.out;

public interface HumanCasePort {
    void createHumanCase(String reason, String evidence, String preferredOptionId);
}
