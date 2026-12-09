import { TestBed } from "@angular/core/testing";
import { describe, expect, it } from "vitest";
import { ProviderComponent } from "./provider.component";
import { providerBrand } from "../core/providers";

describe("Provider identity", () => {
  it("uses the local New Relic brand for a normalized provider identifier", async () => {
    const fixture = TestBed.createComponent(ProviderComponent);
    fixture.componentRef.setInput("value", "newrelic");
    await fixture.whenStable();
    const image = fixture.nativeElement.querySelector("img");
    expect(image.getAttribute("src")).toBe("assets/providers/newrelic.svg");
    expect(image.alt).toBe("");
    expect(fixture.nativeElement.textContent).toContain("New Relic");
    expect(providerBrand("New Relic")?.id).toBe("NEW_RELIC");
    expect(providerBrand("DataDog")?.id).toBe("DATADOG");
  });

  it("renders unknown identifiers as text without requesting an arbitrary logo URL", async () => {
    const fixture = TestBed.createComponent(ProviderComponent);
    const value = "https://untrusted.test/logo.svg";
    fixture.componentRef.setInput("value", value);
    await fixture.whenStable();
    expect(fixture.nativeElement.querySelector("img")).toBeNull();
    expect(fixture.nativeElement.textContent).toContain(value);
  });
});
