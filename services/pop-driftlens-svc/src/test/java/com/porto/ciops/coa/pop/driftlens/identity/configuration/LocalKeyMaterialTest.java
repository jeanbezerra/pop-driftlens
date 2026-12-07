package com.porto.ciops.coa.pop.driftlens.identity.configuration;

import static org.assertj.core.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.nio.file.attribute.*;

class LocalKeyMaterialTest {
    @Test
    void restartingPreservesKeyAndSetupCodeAndKeepsThemPrivate(@TempDir Path directory) throws Exception {
        var first = new LocalKeyMaterial(directory);
        String setup = Files.readString(directory.resolve("setup-token")).strip();
        var restarted = new LocalKeyMaterial(directory);
        assertThat(restarted.signingKey().getEncoded()).isEqualTo(first.signingKey().getEncoded());
        assertThat(restarted.matchesSetupToken(setup)).isTrue();
        assertThat(restarted.matchesSetupToken("wrong")).isFalse();
        var path = directory.resolve("jwt-signing.key");
        var posix = Files.getFileAttributeView(path, PosixFileAttributeView.class);
        if (posix != null) {
            assertThat(posix.readAttributes().permissions()).isEqualTo(PosixFilePermissions.fromString("rw-------"));
        } else {
            var acl = Files.getFileAttributeView(path, AclFileAttributeView.class);
            var owner = acl.getOwner();
            assertThat(acl.getAcl()).allMatch(entry -> entry.principal().equals(owner));
        }
    }
}
