import {
  HttpClient,
  provideHttpClient,
  withInterceptors,
} from "@angular/common/http";
import {
  HttpTestingController,
  provideHttpClientTesting,
} from "@angular/common/http/testing";
import { TestBed } from "@angular/core/testing";
import { Router } from "@angular/router";
import { beforeEach, afterEach, describe, expect, it, vi } from "vitest";
import { ApiService, API_ROOT } from "./api.service";
import { AuthService } from "./auth.service";
import { authInterceptor } from "./auth.interceptor";
import { Identity } from "./models";
import { SessionService } from "./session.service";

const identity: Identity = {
  id: "user-1",
  tenantId: "tenant-1",
  username: "reader",
  enabled: true,
  roles: ["READER"],
  permissions: ["API_READ"],
  environments: ["env-1"],
};

describe("Authentication and HTTP boundary", () => {
  let http: HttpTestingController;
  let api: ApiService;
  let auth: AuthService;
  let session: SessionService;
  const navigate = vi.fn().mockResolvedValue(true);

  beforeEach(() => {
    navigate.mockClear();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
        { provide: Router, useValue: { navigate } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    api = TestBed.inject(ApiService);
    auth = TestBed.inject(AuthService);
    session = TestBed.inject(SessionService);
  });
  afterEach(() => {
    http.verify();
    vi.restoreAllMocks();
  });

  it("keeps false and zero filters while omitting empty optional values", () => {
    api
      .get("/entities", {
        externalId: "HOST-A+B / 1",
        enabled: false,
        afterVersion: 0,
        cursor: "",
        at: undefined,
        domain: null,
      })
      .subscribe();
    const request = http.expectOne((r) => r.url === API_ROOT + "/entities");
    expect(request.request.params.keys()).toEqual([
      "externalId",
      "enabled",
      "afterVersion",
    ]);
    expect(request.request.params.get("externalId")).toBe("HOST-A+B / 1");
    expect(request.request.params.get("enabled")).toBe("false");
    expect(request.request.params.get("afterVersion")).toBe("0");
    request.flush({ items: [] });
  });

  it("logs in, authenticates the identity request, and establishes the real permissions", () => {
    const body = {
      tenantId: "tenant-1",
      username: "reader",
      password: "test-only-password",
    };
    session.token.set("old-token");
    let result: Identity | undefined;
    auth.login(body).subscribe((value) => (result = value));
    const login = http.expectOne(API_ROOT + "/auth/login");
    expect(login.request.method).toBe("POST");
    expect(login.request.body).toEqual(body);
    expect(login.request.headers.has("Authorization")).toBe(false);
    login.flush({ accessToken: "new-token", expiresIn: 900 });
    const me = http.expectOne(API_ROOT + "/auth/me");
    expect(me.request.headers.get("Authorization")).toBe("Bearer new-token");
    me.flush(identity);
    expect(result).toEqual(identity);
    expect(session.can("API_READ")).toBe(true);
    expect(session.can("SECURITY_MANAGE")).toBe(false);
    expect(session.authenticated()).toBe(true);
  });

  it("clears a provisional token if fetching the identity fails", () => {
    auth
      .login({ tenantId: "t", username: "u", password: "p" })
      .subscribe({ error: () => {} });
    http
      .expectOne(API_ROOT + "/auth/login")
      .flush({ accessToken: "temporary", expiresIn: 900 });
    http
      .expectOne(API_ROOT + "/auth/me")
      .flush({}, { status: 500, statusText: "Unavailable" });
    expect(session.token()).toBeNull();
    expect(session.identity()).toBeNull();
  });

  it("uses the setup endpoint without attaching an existing bearer", () => {
    session.token.set("old-token");
    const body = {
      setupToken: "test-setup-code",
      tenantName: "Test tenant",
      username: "admin",
      password: "test-only-password",
    };
    auth.setup(body).subscribe();
    const request = http.expectOne(API_ROOT + "/auth/setup");
    expect(request.request.headers.has("Authorization")).toBe(false);
    expect(request.request.body).toEqual(body);
    request.flush({ accessToken: "setup-token", expiresIn: 900 });
    http.expectOne(API_ROOT + "/auth/me").flush(identity);
    expect(session.token()).toBe("setup-token");
  });

  it("revokes local tokens before clearing the session", () => {
    session.establish("token", identity, 900);
    auth.logout().subscribe();
    const request = http.expectOne(API_ROOT + "/auth/logout");
    expect(request.request.method).toBe("POST");
    expect(request.request.headers.get("Authorization")).toBe("Bearer token");
    expect(session.token()).toBe("token");
    request.flush(null, { status: 204, statusText: "No Content" });
    expect(session.token()).toBeNull();
    expect(session.can("API_READ")).toBe(false);
  });

  it("clears external sessions without calling local-only logout", () => {
    session.establish("external", identity, 900, true);
    auth.logout().subscribe();
    http.expectNone(API_ROOT + "/auth/logout");
    expect(session.token()).toBeNull();
  });

  it("clears the session after a successful password change", () => {
    session.establish("token", identity, 900);
    auth
      .changePassword({
        currentPassword: "old-test-password",
        newPassword: "new-test-password",
      })
      .subscribe();
    const request = http.expectOne(API_ROOT + "/auth/password");
    expect(request.request.method).toBe("PUT");
    request.flush(null, { status: 204, statusText: "No Content" });
    expect(session.token()).toBeNull();
  });

  it("redirects an expired protected request but keeps a forbidden session", () => {
    session.establish("token", identity, 900);
    api.get("/entities").subscribe({ error: () => {} });
    http
      .expectOne(API_ROOT + "/entities")
      .flush({}, { status: 403, statusText: "Forbidden" });
    expect(session.token()).toBe("token");
    expect(navigate).not.toHaveBeenCalled();
    api.get("/providers").subscribe({ error: () => {} });
    http
      .expectOne(API_ROOT + "/providers")
      .flush({}, { status: 401, statusText: "Unauthorized" });
    expect(session.token()).toBeNull();
    expect(navigate).toHaveBeenCalledWith(["/entrar"], {
      queryParams: { expirada: "1" },
    });
  });

  it("does not send credentials outside the API prefix", () => {
    session.establish("token", identity, 900);
    TestBed.inject(HttpClient).get("https://example.test/data").subscribe();
    const request = http.expectOne("https://example.test/data");
    expect(request.request.headers.has("Authorization")).toBe(false);
    request.flush({});
  });

  it("rejects expired external tokens before issuing any HTTP request", () => {
    const token =
      "header." +
      btoa(JSON.stringify({ exp: 1, roles: ["ADMIN"] })) +
      ".signature";
    let failure: Error | undefined;
    auth
      .accessWithToken(token)
      .subscribe({ error: (error) => (failure = error) });
    expect(failure?.message).toContain("expirado");
    expect(session.token()).toBeNull();
    http.expectNone(() => true);
  });

  it("expires a session even when its token and identity signals have not changed", () => {
    const now = vi.spyOn(Date, "now").mockReturnValue(1_000_000);
    session.establish("token", identity, 30);
    expect(session.authenticated()).toBe(true);
    now.mockReturnValue(1_031_000);
    expect(session.authenticated()).toBe(false);
  });

  it("rejects external claims when the backend refuses the token", () => {
    const token =
      "header." +
      btoa(
        JSON.stringify({
          exp: Math.floor(Date.now() / 1000) + 900,
          roles: ["ADMIN"],
        }),
      ) +
      ".signature";
    auth.accessWithToken(token).subscribe({ error: () => {} });
    http
      .expectOne(API_ROOT + "/providers")
      .flush({}, { status: 401, statusText: "Unauthorized" });
    http.expectNone(API_ROOT + "/auth/me");
    expect(session.identity()).toBeNull();
    expect(session.token()).toBeNull();
    expect(session.can("ASSESSMENT_MANAGE")).toBe(false);
  });

  it("validates an external token on the server before accepting claims", () => {
    const token =
      "header." +
      btoa(
        JSON.stringify({
          exp: Math.floor(Date.now() / 1000) + 900,
          sub: "operator",
          tenant_id: "tenant-1",
          roles: ["OPERATOR"],
          environments: ["env-1"],
        }),
      ) +
      ".signature";
    auth.accessWithToken(token).subscribe();
    http.expectOne(API_ROOT + "/providers").flush([]);
    http
      .expectOne(API_ROOT + "/auth/me")
      .flush({}, { status: 404, statusText: "Not Found" });
    expect(session.external()).toBe(true);
    expect(session.can("COLLECTION_WRITE")).toBe(true);
    expect(session.can("ASSESSMENT_MANAGE")).toBe(false);
  });

  it("sends assessment reprocessing options as query parameters", () => {
    api.reprocess("cursor-1", 250).subscribe();
    const request = http.expectOne(
      (r) => r.url === API_ROOT + "/assessments/reprocess",
    );
    expect(request.request.method).toBe("POST");
    expect(request.request.params.get("after")).toBe("cursor-1");
    expect(request.request.params.get("limit")).toBe("250");
    expect(request.request.body).toEqual({});
    request.flush({ runId: "run-1" });
  });
});
