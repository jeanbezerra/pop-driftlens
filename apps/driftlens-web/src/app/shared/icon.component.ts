import { ChangeDetectionStrategy, Component, input } from "@angular/core";
import { ICONS } from "./icons";

@Component({
  selector: "dl-icon",
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<svg
    [attr.viewBox]="icon().viewBox"
    aria-hidden="true"
    focusable="false"
  >
    @for (path of icon().paths; track $index) {
      <path
        [attr.d]="path.d"
        [attr.fill-rule]="path.fillRule"
        [attr.clip-rule]="path.clipRule"
      />
    }
  </svg>`,
  styles: [
    `
      :host {
        display: inline-flex;
        width: 20px;
        height: 20px;
        flex: none;
        vertical-align: middle;
      }
      svg {
        width: 100%;
        height: 100%;
        fill: currentColor;
      }
    `,
  ],
})
export class IconComponent {
  public readonly name = input("grid");
  public icon(): (typeof ICONS)[string] {
    return ICONS[this.name()] ?? ICONS["grid"];
  }
}
