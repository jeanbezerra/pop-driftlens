import {
  ChangeDetectionStrategy,
  Component,
  computed,
  input,
} from "@angular/core";
import { providerBrand } from "../core/providers";

@Component({
  selector: "dl-provider",
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `@if (brand(); as provider) {
      <img
        [src]="provider.logo"
        [alt]="showName() ? '' : provider.name"
        width="24"
        height="24"
      />
      @if (showName()) {
        <span>{{ provider.name }}</span>
      }
    } @else {
      <span>{{ value() || "—" }}</span>
    }`,
  styles: [
    `
      :host {
        display: inline-flex;
        align-items: center;
        gap: 8px;
        vertical-align: middle;
      }
      img {
        display: block;
        flex: none;
        object-fit: contain;
      }
      span {
        overflow-wrap: anywhere;
      }
    `,
  ],
})
export class ProviderComponent {
  public readonly value = input<unknown>("");
  public readonly showName = input(true);
  public readonly brand = computed(() => providerBrand(this.value()));
}
