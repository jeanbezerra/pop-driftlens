import { Component } from "@angular/core";
import { TestBed } from "@angular/core/testing";
import { provideRouter, Router } from "@angular/router";
import { of } from "rxjs";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { AuthService } from "../core/auth.service";
import { CatalogService } from "../core/catalog.service";
import { SessionService } from "../core/session.service";
import { ShellComponent } from "./shell.component";

@Component({ standalone: true, template: "<p>Conteúdo da página</p>" })
class PageStub {}

describe("Hierarchical navigation", () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: "**", component: PageStub }]),
        { provide: CatalogService, useValue: { refresh: vi.fn() } },
        { provide: AuthService, useValue: { logout: () => of(undefined) } },
      ],
    });
    TestBed.inject(SessionService).establish(
      "test-token",
      {
        id: "reader",
        username: "reader",
        tenantId: "test-tenant",
        enabled: true,
        roles: ["READER"],
        permissions: ["API_READ"],
        environments: [],
      },
      900,
    );
  });

  it("filters resources by permission and removes topics that would otherwise be empty", async () => {
    const fixture = TestBed.createComponent(ShellComponent);
    await fixture.whenStable();
    const nav = fixture.nativeElement.querySelector("nav");
    expect(nav.textContent).toContain("Administração");
    expect(nav.textContent).toContain("Provedores e ambientes");
    expect(nav.textContent).not.toContain("Segurança");
    expect(nav.textContent).not.toContain("Banco de dados");
    const session = TestBed.inject(SessionService);
    session.identity.update((identity) => ({
      ...identity!,
      permissions: ["API_READ", "SECURITY_MANAGE"],
    }));
    await fixture.whenStable();
    const security = [...nav.querySelectorAll("details")].find(
      (element: unknown) =>
        (element as HTMLElement)
          .querySelector("summary")
          ?.textContent?.includes("Segurança"),
    ) as HTMLElement;
    expect(security.querySelector("ul a")?.textContent).toContain(
      "Usuários e papéis",
    );
    expect(security.closest("section")?.getAttribute("aria-labelledby")).toBe(
      "nav-area-administration",
    );
  });

  it("expands the current resource topic on navigation and preserves manually opened topics", async () => {
    const fixture = TestBed.createComponent(ShellComponent);
    const router = TestBed.inject(Router);
    await router.navigateByUrl("/inventario/entity-1?at=2026-01-01");
    await fixture.whenStable();
    const topic = [...fixture.nativeElement.querySelectorAll("details")].find(
      (element: unknown) =>
        (element as HTMLElement)
          .querySelector("summary")
          ?.textContent?.includes("Inventário"),
    ) as HTMLDetailsElement;
    expect(topic.open).toBe(true);
    expect(topic.querySelector("a.active")?.getAttribute("aria-current")).toBe(
      "page",
    );
    await router.navigateByUrl("/catalogo");
    await fixture.whenStable();
    expect(fixture.componentInstance.expandedTopics().has("inventory")).toBe(
      true,
    );
    expect(fixture.componentInstance.expandedTopics().has("general")).toBe(
      true,
    );
    topic.open = false;
    topic.dispatchEvent(new Event("toggle"));
    await fixture.whenStable();
    expect(fixture.componentInstance.expandedTopics().has("inventory")).toBe(
      false,
    );
  });
});
