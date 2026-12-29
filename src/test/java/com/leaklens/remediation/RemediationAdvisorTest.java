package com.leaklens.remediation;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.leaklens.model.CredentialType;

class RemediationAdvisorTest {

    @ParameterizedTest
    @EnumSource(CredentialType.class)
    void givesSpecificAndGeneralStepsForEveryType(CredentialType type) {
        List<String> steps = new RemediationAdvisor().stepsFor(type);

        assertTrue(steps.size() >= 3);
        assertTrue(steps.getLast().contains("Git history"));
    }
}
