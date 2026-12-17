package de.quest.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import org.junit.jupiter.api.Test;

class StableArtifactContractTest {
    @Test void releaseDefaultsToStableWithOneRuntimeIdentity() throws Exception {
        var properties = new Properties();
        try (var input = Files.newInputStream(Path.of("gradle.properties"))) {
            properties.load(input);
        }
        assertEquals("stable", properties.getProperty("build_channel"));
        assertEquals("2.7.0", properties.getProperty("mod_version"));

        String gradle = Files.readString(Path.of("build.gradle"));
        assertFalse(gradle.contains("generateBuildFeatures"), "The removed campaign must not have a build flag");
        assertFalse(gradle.contains("+testing"), "The stable build uses the ordinary mod version");
        assertFalse(gradle.contains("archiveClassifier = \"testing\""), "Only one runtime archive is supported");
    }
}
