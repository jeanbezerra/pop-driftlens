package com.porto.ciops.coa.pop.driftlens.identity.configuration;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;

public class LocalKeyMaterial {
    private final SecretKey signingKey;
    private final byte[] setupToken;

    public LocalKeyMaterial(Path directory) throws IOException {
        directory = directory.toAbsolutePath().normalize();
        synchronized (LocalKeyMaterial.class) {
            Files.createDirectories(directory);
            restrict(directory, true);
            try (var channel = FileChannel.open(directory.resolve(".lock"),
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                    var ignored = channel.lock()) {
                signingKey = new SecretKeySpec(loadOrCreate(directory.resolve("jwt-signing.key")), "HmacSHA256");
                setupToken = Base64.getUrlEncoder().withoutPadding()
                        .encode(loadOrCreate(directory.resolve("setup-token")));
            }
        }
    }

    public SecretKey signingKey() { return signingKey; }

    public boolean matchesSetupToken(String candidate) {
        return candidate != null && MessageDigest.isEqual(setupToken,
                candidate.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static byte[] loadOrCreate(Path path) throws IOException {
        if (Files.isSymbolicLink(path)) throw new IOException("Security material cannot be a symbolic link");
        if (!Files.exists(path)) {
            byte[] bytes = new byte[32];
            new SecureRandom().nextBytes(bytes);
            Files.createFile(path);
            restrict(path, false);
            Files.writeString(path, Base64.getUrlEncoder().withoutPadding().encodeToString(bytes),
                    StandardOpenOption.TRUNCATE_EXISTING);
        }
        restrict(path, false);
        byte[] decoded;
        try {
            decoded = Base64.getUrlDecoder().decode(Files.readString(path).strip());
        } catch (IllegalArgumentException failure) {
            throw new IOException("Invalid security material in " + path.getFileName(), failure);
        }
        if (decoded.length != 32) throw new IOException("Security material must contain 256 bits");
        return decoded;
    }

    private static void restrict(Path path, boolean directory) throws IOException {
        var posix = Files.getFileAttributeView(path, PosixFileAttributeView.class);
        if (posix != null) {
            posix.setPermissions(PosixFilePermissions.fromString(directory ? "rwx------" : "rw-------"));
            return;
        }
        var acl = Files.getFileAttributeView(path, AclFileAttributeView.class);
        if (acl != null) {
            var entry = AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(acl.getOwner())
                    .setPermissions(EnumSet.allOf(AclEntryPermission.class));
            if (directory) entry.setFlags(AclEntryFlag.DIRECTORY_INHERIT, AclEntryFlag.FILE_INHERIT);
            acl.setAcl(List.of(entry.build()));
            return;
        }
        throw new IOException("Security directory requires owner-only filesystem permissions");
    }
}
