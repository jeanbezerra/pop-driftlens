import { provideHttpClient } from "@angular/common/http";
import {
  HttpTestingController,
  provideHttpClientTesting,
} from "@angular/common/http/testing";
import { TestBed } from "@angular/core/testing";
import { Router } from "@angular/router";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { API_ROOT } from "../../core/api.service";
import { SessionService } from "../../core/session.service";
import { CollectionsComponent } from "./collections.component";
import { CollectionProvider } from "./collection-config";
import { COLUMN_PREFERENCE_KEY } from "./collection-columns";

const providers: CollectionProvider[] = [
  {
    id: "DYNATRACE",
    name: "Dynatrace",
    collectionSupported: true,
    collectionCapabilities: [
      {
        domain: "HOST",
        configurationFields: [
          {
            key: "from",
            label: "Janela",
            type: "text",
            required: false,
            defaultValue: "now-2h",
            description: "",
          },
          {
            key: "ownershipEnabled",
            label: "Responsabilidade",
            type: "boolean",
            required: false,
            defaultValue: false,
            description: "",
          },
        ],
        syncModes: ["FULL_SYNC", "RECONCILIATION"],
        minIntervalSeconds: 60,
        maxIntervalSeconds: 86400,
      },
      {
        domain: "MONITORING_CONFIGURATION",
        configurationFields: [
          {
            key: "schemas",
            label: "Schemas",
            type: "string-list",
            required: true,
            defaultValue: [],
            description: "",
          },
        ],
        syncModes: ["FULL_SYNC"],
        minIntervalSeconds: 60,
        maxIntervalSeconds: 86400,
      },
      {
        domain: "KUBERNETES",
        configurationFields: [
          {key:"clusterUid", label:"Cluster", type:"text", required:true, defaultValue:"", description:""},
          {key:"namespaces", label:"Namespaces", type:"string-list", required:false, defaultValue:[], description:""},
          {key:"lookbackSeconds", label:"Janela móvel", type:"integer", required:false, defaultValue:1800, description:""},
          {key:"events", label:"Eventos", type:"boolean", required:false, defaultValue:true, description:""},
          {key:"stability", label:"Estabilidade", type:"boolean", required:false, defaultValue:true, description:""},
        ],
        syncModes:["FULL_SYNC"], minIntervalSeconds:60, maxIntervalSeconds:86400,
      },
    ],
  },
  {
    id: "DATADOG",
    name: "Datadog",
    collectionSupported: false,
    collectionCapabilities: [],
  },
];

describe("Collections configuration and catalog", () => {
  let http: HttpTestingController;
  let page: CollectionsComponent;
  beforeEach(() => {
    localStorage.removeItem(COLUMN_PREFERENCE_KEY);
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: Router, useValue: { navigate: vi.fn() } },
      ],
    });
    TestBed.inject(SessionService).identity.set({
      id: "operator",
      username: "operator",
      tenantId: "tenant",
      roles: ["OPERATOR"],
      permissions: ["COLLECTION_WRITE"],
      enabled: true,
      environments: ["env-1"],
    });
    http = TestBed.inject(HttpTestingController);
    page = TestBed.runInInjectionContext(() => new CollectionsComponent());
    http.expectOne(API_ROOT + "/providers").flush(providers);
    http
      .expectOne(API_ROOT + "/environments")
      .flush([
        {
          id: "env-1",
          name: "Produção",
          kubernetes_ready:true,
          provider_id: "DYNATRACE",
          enabled: true,
        },
      ]);
    http
      .expectOne((r) => r.url === API_ROOT + "/collections")
      .flush({ items: [{ id: "c1" }], nextCursor: "cursor-1" });
  });
  afterEach(() => {
    http.verify();
    localStorage.removeItem(COLUMN_PREFERENCE_KEY);
  });

  it("preserves applied filters on next and previous pages while the draft filters change", () => {
    page.filters.enabled = "false";
    page.filters.search = "prod";
    page.load();
    const search = http.expectOne((r) => r.url === API_ROOT + "/collections");
    expect(search.request.params.get("enabled")).toBe("false");
    search.flush({ items: [{ id: "c1" }], nextCursor: "next" });
    page.filters.search = "not-applied";
    page.nextPage();
    const next = http.expectOne((r) => r.url === API_ROOT + "/collections");
    expect(next.request.params.get("search")).toBe("prod");
    expect(next.request.params.get("cursor")).toBe("next");
    next.flush({ items: [{ id: "c2" }] });
    expect(page.rows()).toHaveLength(1);
    expect(page.pageIndex()).toBe(1);
    page.previousPage();
    const previous = http.expectOne((r) => r.url === API_ROOT + "/collections");
    expect(previous.request.params.has("cursor")).toBe(false);
    expect(previous.request.params.get("enabled")).toBe("false");
    previous.flush({ items: [{ id: "c1" }], nextCursor: "next" });
    expect(page.pageIndex()).toBe(0);
  });

  it("keeps the previous query and cursor usable when a new search fails", () => {
    page.filters.search = "new-query";
    page.load();
    http
      .expectOne((r) => r.url === API_ROOT + "/collections")
      .flush({}, { status: 500, statusText: "Unavailable" });
    page.nextPage();
    const next = http.expectOne((r) => r.url === API_ROOT + "/collections");
    expect(next.request.params.has("search")).toBe(false);
    expect(next.request.params.get("cursor")).toBe("cursor-1");
    next.flush({ items: [] });
  });

  it("shows only available resources and clears choices when changing providers", () => {
    page.create();
    page.form.environmentId = "env-1";
    expect(page.form.domain).toBe("HOST");
    expect(page.fieldValues["from"]).toBe("now-2h");
    page.selectProvider("DATADOG");
    expect(page.form.environmentId).toBe("");
    expect(page.form.domain).toBe("");
    expect(page.canEdit()).toBe(false);
    expect(page.capabilities()).toEqual([]);
    page.save();
    http.expectNone((r) => r.method === "POST");
  });

  it("requires and serializes the parameters of the selected resource", () => {
    page.create();
    page.form.environmentId = "env-1";
    page.selectDomain("MONITORING_CONFIGURATION");
    page.save();
    expect(page.formError()).toContain("Schemas");
    http.expectNone((r) => r.method === "POST");
    page.fieldValues["schemas"] =
      "builtin:host.monitoring\nbuiltin:host.monitoring\nbuiltin:alerting.profile";
    page.save();
    const request = http.expectOne(API_ROOT + "/collections");
    expect(request.request.body.config).toEqual({
      schemas: ["builtin:host.monitoring", "builtin:alerting.profile"],
    });
    request.flush({ id: "new-collection" });
    http
      .expectOne((r) => r.url === API_ROOT + "/collections")
      .flush({ items: [] });
  });

  it("preserves advanced fields and omitted provider defaults during an unrelated edit", () => {
    page.open({ id: "c1", provider_id: "DYNATRACE", in_flight: false });
    http
      .expectOne(API_ROOT + "/collections/c1")
      .flush({
        id: "c1",
        environment_id: "env-1",
        domain: "HOST",
        interval_seconds: 720,
        enabled: true,
        config: { requiredTags: ["owner"] },
      });
    page.form.intervalSeconds = 3600;
    page.save();
    const request = http.expectOne(API_ROOT + "/collections/c1");
    expect(request.request.method).toBe("PUT");
    expect(request.request.body.config).toEqual({ requiredTags: ["owner"] });
    request.flush({ id: "c1" });
    http
      .expectOne((r) => r.url === API_ROOT + "/collections")
      .flush({ items: [] });
  });

  it("blocks edits and manual runs for a collection already in flight", () => {
    const row = {
      id: "c1",
      domain: "HOST",
      provider_id: "DYNATRACE",
      in_flight: true,
    };
    page.open(row);
    http
      .expectOne(API_ROOT + "/collections/c1")
      .flush({
        ...row,
        environment_id: "env-1",
        interval_seconds: 720,
        config: {},
        enabled: true,
      });
    expect(page.canEdit()).toBe(false);
    expect(page.canRun(row)).toBe(false);
    page.save();
    page.requestSync(row);
    http.expectNone((r) => r.method === "POST" || r.method === "PUT");
  });

  it("persists visible columns as preferences without making an API request", () => {
    const input = document.createElement("input");
    input.type = "checkbox";
    input.checked = true;
    page.toggleColumn("last_error_code", { target: input } as unknown as Event);
    expect(page.visibleColumns().map((column) => column.key)).toContain(
      "last_error_code",
    );
    expect(JSON.parse(localStorage.getItem(COLUMN_PREFERENCE_KEY)!)).toContain(
      "last_error_code",
    );
    page.resetColumns();
    expect(page.visibleKeys()).not.toContain("last_error_code");
    expect(page.visibleKeys()).toContain("actions");
    http.expectNone(() => true);
  });
  it("saves a scheduled Kubernetes collector with a relative window through the standard endpoint", () => {
    page.create();page.form.environmentId="env-1";page.selectDomain("KUBERNETES");
    expect(page.canEdit()).toBe(true);expect(page.form.enabled).toBe(true);expect(page.domainLabels["KUBERNETES"]).toBe("Kubernetes");
    page.fieldValues['clusterUid']='cluster';page.fieldValues['namespaces']='prod';page.form.intervalSeconds=300;
    page.save();
    const request=http.expectOne(API_ROOT + '/collections');
    expect(request.request.body).toEqual(expect.objectContaining({domain:'KUBERNETES',enabled:true,intervalSeconds:300,
      config:{clusterUid:'cluster',namespaces:['prod'],lookbackSeconds:1800,events:true,stability:true}}));
    request.flush({id:'k1'});http.expectOne(r=>r.url===API_ROOT+'/collections').flush({items:[]});
  });
  it("opens legacy Kubernetes definitions for editing and supports Execute using the configured collector", () => {
    const row={id:'k1',domain:'KUBERNETES',provider_id:'DYNATRACE',environment_id:'env-1',in_flight:false};
    page.open(row);http.expectOne(API_ROOT+'/collections/k1').flush({...row,interval_seconds:300,enabled:false,config:{}});
    expect(page.editingId).toBe('k1');expect(page.canEdit()).toBe(true);
    page.requestSync(row);expect(page.syncModes).toEqual(['FULL_SYNC']);
    page.sync();const request=http.expectOne(API_ROOT+'/collections/k1/sync');
    expect(request.request.body).toEqual({mode:'FULL_SYNC'});request.flush({executionId:'run'});
  });
  it("rejects Kubernetes windows outside limits and clears scope when the environment changes", () => {
    page.create();page.form.environmentId='env-1';page.selectDomain('KUBERNETES');
    page.fieldValues['clusterUid']='cluster';page.fieldValues['lookbackSeconds']='86401';page.save();
    expect(page.formError()).toContain('300 e 86400');http.expectNone(r=>r.method==='POST');
    page.clearKubernetesScope();expect(page.fieldValues['clusterUid']).toBe('');expect(page.fieldValues['namespaces']).toBe('');
  });

  it("keeps registered environments visible and selected when switching to Kubernetes", () => {
    page.catalog.environments.set([
      {id:'env-1',provider_id:'DYNATRACE',enabled:true,kubernetes_ready:true},
      {id:'unprepared',provider_id:'DYNATRACE',enabled:true,kubernetes_ready:false},
      {id:'paused',provider_id:'DYNATRACE',enabled:false,kubernetes_ready:true},
      {id:'legacy',provider_id:'DYNATRACE',enabled:true},
      {id:'other-provider',provider_id:'DATADOG',enabled:true},
    ]);
    page.create();page.form.environmentId='unprepared';page.selectDomain('KUBERNETES');
    expect(page.availableEnvironments().map(e=>e['id'])).toEqual(['env-1','unprepared','paused','legacy']);
    expect(page.form.environmentId).toBe('unprepared');
    page.selectDomain('HOST');expect(page.form.environmentId).toBe('unprepared');expect(page.availableEnvironments()).toHaveLength(4);
  });

  it("does not lose the selected environment when Kubernetes readiness changes or is missing", () => {
    page.create();page.form.environmentId='env-1';page.selectDomain('KUBERNETES');
    page.catalog.environments.update(environments=>environments.map(env=>({...env,kubernetes_ready:false})));
    page.selectDomain('HOST');page.selectDomain('KUBERNETES');
    expect(page.availableEnvironments().map(e=>e['id'])).toContain('env-1');expect(page.form.environmentId).toBe('env-1');
    page.catalog.environments.update(environments=>environments.map(({kubernetes_ready,...env})=>env));
    page.selectDomain('HOST');page.selectDomain('KUBERNETES');
    expect(page.availableEnvironments().map(e=>e['id'])).toContain('env-1');expect(page.form.environmentId).toBe('env-1');
  });

});
