import { provideHttpClient } from "@angular/common/http";
import {
  HttpTestingController,
  provideHttpClientTesting,
} from "@angular/common/http/testing";
import { TestBed } from "@angular/core/testing";
import { ActivatedRoute, convertToParamMap, Router } from "@angular/router";
import { beforeEach, afterEach, describe, expect, it, vi } from "vitest";
import { API_ROOT } from "../core/api.service";
import { CatalogService } from "../core/catalog.service";
import { InventoryComponent } from "./inventory/inventory.component";
import { CollectionsComponent } from "./collections/collections.component";
import { PoliciesComponent } from "./policies/policies.component";
import { RulesComponent } from "./rules/rules.component";
import { ExecutionsComponent } from "./executions/executions.component";
import { EntityComponent } from "./inventory/entity.component";
import { of } from "rxjs";
import { SessionService } from "../core/session.service";

describe("Portal resource flows", () => {
  let http: HttpTestingController;
  const route = {
    paramMap: of(convertToParamMap({ id: "entity-1" })),
    snapshot: {
      data: {},
      queryParamMap: convertToParamMap({
        domain: "HOST",
        environment: "env-1",
      }),
    },
  };
  const navigate = vi.fn().mockResolvedValue(true);
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: ActivatedRoute, useValue: route },
        { provide: Router, useValue: { navigate } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(CatalogService).environments.set([
      { id: "env-1", name: "Homologação" },
    ]);
  });
  afterEach(() => http.verify());

  it("paginates entity versions using version numbers instead of UUID cursors", () => {
    const page = TestBed.runInInjectionContext(() => new EntityComponent());
    http.expectOne(API_ROOT + "/entities/entity-1").flush({ id: "entity-1" });
    page.selectTab("versions");
    const first = http.expectOne((r) => r.url.endsWith("/entity-1/versions"));
    expect(first.request.params.get("afterVersion")).toBe("0");
    expect(first.request.params.has("cursor")).toBe(false);
    first.flush([{ id: "version-id", version: 25 }]);
    page.loadTab(false);
    const next = http.expectOne((r) => r.url.endsWith("/entity-1/versions"));
    expect(next.request.params.get("afterVersion")).toBe("25");
    next.flush([{ id: "version-id-2", version: 26 }]);
    expect(page.rows()).toHaveLength(2);
  });

  it("ignores a previous tab response when the user has switched views", () => {
    const page = TestBed.runInInjectionContext(() => new EntityComponent());
    http.expectOne(API_ROOT + "/entities/entity-1").flush({ id: "entity-1" });
    page.selectTab("relationships");
    const relationships = http.expectOne((r) =>
      r.url.endsWith("/entity-1/relationships"),
    );
    expect(relationships.request.params.has("afterVersion")).toBe(false);
    page.selectTab("changes");
    http
      .expectOne((r) => r.url.endsWith("/entity-1/changes"))
      .flush({ items: [{ id: "change-1" }] });
    relationships.flush({ items: [{ id: "relationship-1" }] });
    expect(page.rows()[0]["id"]).toBe("change-1");
  });

  it("uses mutually exclusive version and date comparison parameters", () => {
    const page = TestBed.runInInjectionContext(() => new EntityComponent());
    http.expectOne(API_ROOT + "/entities/entity-1").flush({ id: "entity-1" });
    page.compare();
    const versions = http.expectOne((r) => r.url.endsWith("/entity-1/compare"));
    expect(versions.request.params.get("fromVersion")).toBe("1");
    expect(versions.request.params.has("fromDate")).toBe(false);
    versions.flush({ patch: [], from: {}, to: {} });
    page.compareMode = "dates";
    page.fromDate = "2026-01-01T00:00";
    page.toDate = "2026-01-02T00:00";
    page.compare();
    const dates = http.expectOne((r) => r.url.endsWith("/entity-1/compare"));
    expect(dates.request.params.has("fromVersion")).toBe(false);
    expect(dates.request.params.get("fromDate")).toBe(
      new Date(page.fromDate).toISOString(),
    );
    dates.flush({ patch: [], from: {}, to: {} });
  });

  it("opens a catalog domain with its environment and preserves filters across cursor pages", () => {
    const page = TestBed.runInInjectionContext(() => new InventoryComponent());
    const first = http.expectOne(
      (r) => r.url === API_ROOT + "/domains/HOST/entities",
    );
    expect(first.request.params.get("environment")).toBe("env-1");
    first.flush({
      items: [
        {
          id: "e1",
          external_id: "HOST-1",
          environment_id: "env-1",
          domain: "HOST",
        },
      ],
      nextCursor: "next-1",
    });
    page.filters.environment = "unapplied-environment";
    page.load(false);
    const next = http.expectOne(
      (r) => r.url === API_ROOT + "/domains/HOST/entities",
    );
    expect(next.request.params.get("cursor")).toBe("next-1");
    expect(next.request.params.get("environment")).toBe("env-1");
    next.flush({ items: [{ id: "e2", external_id: "HOST-2" }] });
    expect(page.rows()).toHaveLength(2);
    expect(page.rows()[0]["environmentName"]).toBe("Homologação");
    expect(page.cursor()).toBeNull();
  });

  it("preserves the submitted comparison domain and instants while paging", () => {
    const page = TestBed.runInInjectionContext(() => new InventoryComponent());
    http
      .expectOne((r) => r.url.endsWith("/domains/HOST/entities"))
      .flush({ items: [] });
    page.compareDomain = "SERVICE";
    page.compareFrom = "2026-01-01T00:00";
    page.compareTo = "2026-01-02T00:00";
    page.compare();
    http
      .expectOne((r) => r.url.endsWith("/domains/SERVICE/compare"))
      .flush({ items: [{ id: "one" }], nextCursor: "comparison-next" });
    page.compareDomain = "HOST";
    page.compareTo = "";
    page.compare(false);
    const next = http.expectOne((r) =>
      r.url.endsWith("/domains/SERVICE/compare"),
    );
    expect(next.request.params.get("cursor")).toBe("comparison-next");
    expect(next.request.params.has("to")).toBe(true);
    next.flush({ items: [{ id: "two" }] });
    expect(page.compareResult()?.items).toHaveLength(2);
  });

  it("does not issue a comparison with reversed dates", () => {
    const page = TestBed.runInInjectionContext(() => new InventoryComponent());
    http
      .expectOne((r) => r.url.endsWith("/domains/HOST/entities"))
      .flush({ items: [] });
    page.compareFrom = "2026-02-01T00:00";
    page.compareTo = "2026-01-01T00:00";
    page.compare();
    expect(page.compareError()).toContain("anterior");
    http.expectNone((r) => r.url.endsWith("/compare"));
  });

  function collectionPage(): CollectionsComponent {
    const session = TestBed.inject(SessionService);
    session.identity.set({
      id: "user",
      username: "operator",
      tenantId: "tenant",
      enabled: true,
      roles: ["OPERATOR"],
      permissions: ["COLLECTION_WRITE"],
      environments: ["env-1"],
    });
    const page = TestBed.runInInjectionContext(
      () => new CollectionsComponent(),
    );
    http
      .expectOne(API_ROOT + "/providers")
      .flush([
        {
          id: "DYNATRACE",
          name: "Dynatrace",
          collectionSupported: true,
          collectionCapabilities: [
            {
              domain: "HOST",
              configurationFields: [],
              syncModes: ["FULL_SYNC", "RECONCILIATION"],
              minIntervalSeconds: 60,
              maxIntervalSeconds: 86400,
            },
          ],
        },
      ]);
    http
      .expectOne(API_ROOT + "/environments")
      .flush([
        {
          id: "env-1",
          name: "Homologação",
          provider_id: "DYNATRACE",
          enabled: true,
        },
      ]);
    http.expectOne((r) => r.url.endsWith("/collections")).flush({ items: [] });
    page.create();
    return page;
  }

  it("parses collection configuration before creating it and follows accepted execution IDs", () => {
    const page = collectionPage();
    page.form = {
      environmentId: "env-1",
      domain: "HOST",
      intervalSeconds: 720,
      enabled: true,
      config: '{"pageSize":100}',
    };
    page.save();
    const save = http.expectOne(API_ROOT + "/collections");
    expect(save.request.body.config).toEqual({ pageSize: 100 });
    expect(save.request.body.environmentId).toBe("env-1");
    save.flush({ id: "collection-1" });
    http.expectOne((r) => r.url.endsWith("/collections")).flush({ items: [] });
    page.requestSync({
      id: "collection-1",
      provider_id: "DYNATRACE",
      environment_id: "env-1",
      domain: "HOST",
    });
    page.syncMode = "RECONCILIATION";
    page.sync();
    const sync = http.expectOne(API_ROOT + "/collections/collection-1/sync");
    expect(sync.request.body).toEqual({ mode: "RECONCILIATION" });
    sync.flush(
      { executionId: "execution-1" },
      { status: 202, statusText: "Accepted" },
    );
    expect(navigate).toHaveBeenCalledWith(["/execucoes"], {
      queryParams: { id: "execution-1" },
    });
  });

  it("blocks malformed collection configuration without issuing a mutation", () => {
    const page = collectionPage();
    page.form.environmentId = "env-1";
    page.form.config = "[]";
    page.save();
    expect(page.formError()).toContain("objeto JSON");
    http.expectNone((r) => r.method === "POST");
  });

  it("creates all four normalization path sets and reads the API field names", () => {
    const page = TestBed.runInInjectionContext(() => new PoliciesComponent());
    http.expectOne(API_ROOT + "/normalization-policies/HOST").flush([]);
    page.form = {
      version: "2.0",
      included: "/value\n/value",
      excluded: "/metadata",
      timestampPaths: "/observedAt",
      unorderedPaths: "/tags",
    };
    page.save();
    const save = http.expectOne(API_ROOT + "/normalization-policies/HOST");
    expect(save.request.body).toEqual({
      version: "2.0",
      included: ["/value"],
      excluded: ["/metadata"],
      timestampPaths: ["/observedAt"],
      unorderedPaths: ["/tags"],
    });
    save.flush({ id: "policy-1" });
    http
      .expectOne(API_ROOT + "/normalization-policies/HOST")
      .flush([{ version: "2.0", timestamp_paths: '["/observedAt"]' }]);
    expect(page.columns.map((c) => c.key)).toContain("timestamp_paths");
    expect(page.rows()[0]["timestamp_paths"]).toBe('["/observedAt"]');
  });

  it("appends rule updates to the selected rule while preserving the declarative JSON", () => {
    const page = TestBed.runInInjectionContext(() => new RulesComponent());
    http
      .expectOne((r) => r.url.endsWith("/assessment-rules"))
      .flush({ items: [] });
    page.editingId = "rule-1";
    page.form = {
      name: "Enabled",
      definition:
        '{"path":"/value/enabled","operator":"EQUALS","after":false,"classification":"REGRESSION","criticality":"HIGH"}',
    };
    page.save();
    const save = http.expectOne(API_ROOT + "/assessment-rules/rule-1");
    expect(save.request.method).toBe("PUT");
    expect(save.request.body.definition.after).toBe(false);
    save.flush({ id: "rule-1" });
    http
      .expectOne((r) => r.url.endsWith("/assessment-rules"))
      .flush({ items: [] });
  });

  it("uses cooperative cancellation and reloads the execution state", () => {
    const page = TestBed.runInInjectionContext(() => new ExecutionsComponent());
    http
      .expectOne((r) => r.url.endsWith("/collections/executions"))
      .flush({ items: [] });
    page.detail.set({ id: "execution-1", status: "RUNNING" });
    expect(page.active()).toBe(true);
    page.cancel();
    const cancel = http.expectOne(
      API_ROOT + "/collections/executions/execution-1/cancel",
    );
    expect(cancel.request.method).toBe("POST");
    cancel.flush(null, { status: 202, statusText: "Accepted" });
    http
      .expectOne(API_ROOT + "/collections/executions/execution-1")
      .flush({ id: "execution-1", status: "CANCELLED" });
    http
      .expectOne((r) => r.url.endsWith("/collections/executions"))
      .flush({ items: [] });
    expect(page.active()).toBe(false);
  });
});
