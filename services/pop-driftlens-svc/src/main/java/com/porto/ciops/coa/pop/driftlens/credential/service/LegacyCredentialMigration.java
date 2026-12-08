package com.porto.ciops.coa.pop.driftlens.credential.service;

import com.porto.ciops.coa.pop.driftlens.credential.repository.CredentialRepository;
import java.util.UUID;
import org.slf4j.*;
import org.springframework.boot.*;
import org.springframework.stereotype.Component;

@Component
public class LegacyCredentialMigration implements ApplicationRunner {
  private static final Logger LOG = LoggerFactory.getLogger(LegacyCredentialMigration.class);
  private final CredentialRepository repository;
  private final CredentialService service;

  public LegacyCredentialMigration(CredentialRepository repository, CredentialService service) {
    this.repository = repository;
    this.service = service;
  }

  public void run(ApplicationArguments args) {
    for (var row : repository.legacyBindings())
      try {
        service.importLegacy(
            (UUID) row.get("tenant_id"),
            (UUID) row.get("environment_id"),
            (String) row.get("provider_id"),
            (String) row.get("kind"),
            (String) row.get("secret_ref"),
            (Boolean) row.get("platform"));
      } catch (RuntimeException unavailable) {
        LOG.warn(
            "Legacy credential migration pending for environment {}. Configure a saved credential"
                + " in the portal.",
            row.get("environment_id"));
      }
  }
}
