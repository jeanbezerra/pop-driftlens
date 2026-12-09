import { Component } from "@angular/core";
import { TestBed } from "@angular/core/testing";
import { FormsModule } from "@angular/forms";
import { describe, expect, it } from "vitest";
import { InputComponent, TableComponent } from "./ui";

@Component({
  standalone: true,
  imports: [FormsModule, InputComponent],
  template: `<form #form="ngForm" (ngSubmit)="submitted = value">
    <dl-input
      label="Usuário"
      name="username"
      [(ngModel)]="value"
      [required]="true"
    /><span class="valid">{{ form.valid }}</span>
  </form>`,
})
class FormHost {
  public value = "";
  public submitted = "";
}

describe("Angular adapters and safe data rendering", () => {
  it("propagates user input through ngModel and keeps the field label associated", async () => {
    const fixture = TestBed.createComponent(FormHost);
    await fixture.whenStable();
    const input = fixture.nativeElement.querySelector(
      "fluent-text-input",
    ) as HTMLInputElement;
    const label = fixture.nativeElement.querySelector(
      "label",
    ) as HTMLLabelElement;
    expect(input.getAttribute("aria-labelledby")).toBe(label.id);
    expect(label.htmlFor).toBe(input.id);
    expect(fixture.nativeElement.querySelector(".valid").textContent).toBe(
      "false",
    );
    input.value = "operator";
    input.dispatchEvent(new Event("input", { bubbles: true }));
    await fixture.whenStable();
    expect(fixture.componentInstance.value).toBe("operator");
    expect(fixture.nativeElement.querySelector(".valid").textContent).toBe(
      "true",
    );
    fixture.nativeElement
      .querySelector("form")
      .dispatchEvent(new Event("submit", { bubbles: true, cancelable: true }));
    expect(fixture.componentInstance.submitted).toBe("operator");
    fixture.componentInstance.value = "server-value";
    fixture.changeDetectorRef.markForCheck();
    fixture.detectChanges();
    await Promise.resolve();
    fixture.detectChanges();
    await fixture.whenStable();
    expect(input.value).toBe("server-value");
  });

  it("renders payload text without interpreting HTML or inventing missing values", async () => {
    const fixture = TestBed.createComponent(TableComponent);
    fixture.componentRef.setInput("columns", [
      { key: "name", label: "Nome" },
      { key: "value", label: "Valor" },
    ]);
    fixture.componentRef.setInput("rows", [
      { id: "1", name: "<img src=x onerror=alert(1)>", value: null },
    ]);
    await fixture.whenStable();
    expect(fixture.nativeElement.querySelector("img")).toBeNull();
    expect(fixture.nativeElement.textContent).toContain(
      "<img src=x onerror=alert(1)>",
    );
    expect(fixture.nativeElement.textContent).toContain("—");
    expect(fixture.nativeElement.querySelector("caption")).not.toBeNull();
  });
});
