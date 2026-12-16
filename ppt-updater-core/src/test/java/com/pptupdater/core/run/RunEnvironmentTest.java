package com.pptupdater.core.run;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class RunEnvironmentTest {

    @Test
    void windowsUserWithDomainAndComputerName() {
        var env = RunEnvironment.of(Map.of("USERNAME", "mmuster", "USERDOMAIN", "FIRMA", "COMPUTERNAME", "PC-0815"),
                null, null, "ignoriert");
        assertThat(env).isEqualTo(new RunEnvironment("FIRMA\\mmuster", "PC-0815"));
        assertThat(RunEnvironment.describe(env.user(), env.host())).isEqualTo("FIRMA\\mmuster @ PC-0815");
    }

    @Test
    void localWindowsAccountWithoutDomain() {
        var env = RunEnvironment.of(Map.of("USERNAME", "mmuster", "USERDOMAIN", "PC-0815", "COMPUTERNAME", "PC-0815"),
                null, null, null);
        assertThat(env.user()).isEqualTo("mmuster");
    }

    @Test
    void otherSystemsUseUserNameAndHostname() {
        var env = RunEnvironment.of(Map.of("HOSTNAME", "build01"), null, null, "karl");
        assertThat(env).isEqualTo(new RunEnvironment("karl", "build01"));
    }

    @Test
    void fixedValuesWin() {
        var env = RunEnvironment.of(Map.of("USERNAME", "x", "COMPUTERNAME", "y"), "MUSTER\\mmuster", " PC-4711 ", "z");
        assertThat(env).isEqualTo(new RunEnvironment("MUSTER\\mmuster", "PC-4711"));
    }

    @Test
    void describeHandlesUnknownValues() {
        assertThat(RunEnvironment.describe(null, null)).isEmpty();
        assertThat(RunEnvironment.describe("mmuster", null)).isEqualTo("mmuster @ ?");
    }
}
