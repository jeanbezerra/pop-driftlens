import {
  AfterViewInit,
  OnDestroy,
  ChangeDetectionStrategy,
  Component,
  CUSTOM_ELEMENTS_SCHEMA,
  ElementRef,
  forwardRef,
  input,
  output,
  signal,
  viewChild,
} from "@angular/core";
import { ControlValueAccessor, NG_VALUE_ACCESSOR } from "@angular/forms";
import { DatePipe } from "@angular/common";
import { ProviderComponent } from "./provider.component";
import { json, Row } from "../core/models";

@Component({
  selector: "dl-button",
  standalone: true,
  schemas: [CUSTOM_ELEMENTS_SCHEMA],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<fluent-button
    [appearance]="appearance()"
    [disabled]="disabled() || busy()"
    [type]="type()"
    (click)="activate($event)"
  >
    @if (busy()) {
      <fluent-spinner
        slot="start"
        size="tiny"
        aria-label="Aguarde"
      ></fluent-spinner>
    }
    <ng-content
  /></fluent-button>`,
})
export class ButtonComponent {
  public readonly appearance = input("secondary");
  public readonly disabled = input(false);
  public readonly busy = input(false);
  public readonly type = input("button");
  public readonly pressed = output<void>();
  public activate(event: Event): void {
    if (this.disabled() || this.busy()) {
      event.preventDefault();
      event.stopPropagation();
      return;
    }
    this.pressed.emit();
  }
}

@Component({
  selector: "dl-input",
  standalone: true,
  schemas: [CUSTOM_ELEMENTS_SCHEMA],
  providers: [
    {
      provide: NG_VALUE_ACCESSOR,
      useExisting: forwardRef(() => InputComponent),
      multi: true,
    },
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<fluent-field
    ><label slot="label" [id]="fieldId + '-label'" [attr.for]="fieldId"
      >{{ label() }}
      @if (required()) {
        <span class="required" aria-hidden="true"> *</span>
      }</label
    ><fluent-text-input
      slot="input"
      [id]="fieldId"
      [attr.aria-labelledby]="fieldId + '-label'"
      [attr.aria-describedby]="hint() ? fieldId + '-hint' : null"
      [type]="type()"
      [value]="value()"
      [disabled]="disabled()"
      [required]="required()"
      [attr.autocomplete]="autocomplete()"
      [attr.placeholder]="placeholder()"
      [attr.minlength]="minlength()"
      (input)="change($event)"
      (focusout)="touch()"
    ></fluent-text-input>
    @if (hint()) {
      <span slot="message" class="field-hint" [id]="fieldId + '-hint'">{{
        hint()
      }}</span>
    }
  </fluent-field>`,
  styles: [
    `
      :host {
        display: block;
      }
      fluent-field {
        display: grid;
        grid-template-columns: minmax(0, 1fr);
        justify-items: stretch;
        width: 100%;
        min-width: 0;
      }
      fluent-text-input {
        display: block;
        max-width: none;
        width: 100%;
        min-width: 0;
      }
    `,
  ],
})
export class InputComponent implements ControlValueAccessor {
  public readonly fieldId = "field-" + crypto.randomUUID();
  public readonly label = input.required<string>();
  public readonly type = input("text");
  public readonly required = input(false);
  public readonly placeholder = input("");
  public readonly hint = input("");
  public readonly autocomplete = input("off");
  public readonly minlength = input<number | null>(null);
  public readonly value = signal("");
  public readonly disabled = signal(false);
  private onChange: (value: string) => void = () => {};
  private onTouched: () => void = () => {};
  public writeValue(value: unknown): void {
    this.value.set(value == null ? "" : String(value));
  }
  public registerOnChange(fn: (value: string) => void): void {
    this.onChange = fn;
  }
  public registerOnTouched(fn: () => void): void {
    this.onTouched = fn;
  }
  public setDisabledState(value: boolean): void {
    this.disabled.set(value);
  }
  public change(event: Event): void {
    const value = (event.target as HTMLInputElement).value;
    this.value.set(value);
    this.onChange(value);
  }
  public touch(): void {
    this.onTouched();
  }
}

const LABELS: Record<string, string> = {
  HEALTHY: "Saudável", ATTENTION: "Atenção", DEGRADED: "Degradado", INCONCLUSIVE: "Inconclusivo",
  COMPLETED: "Concluída",
  FAILED: "Falhou",
  RUNNING: "Em execução",
  QUEUED: "Na fila",
  PENDING: "Pendente",
  PARTIALLY_COMPLETED: "Parcial",
  CANCELLED: "Cancelada",
  ACTIVE: "Ativa",
  MISSING: "Ausente",
  DELETED: "Excluída",
  OUT_OF_SCOPE: "Fora do escopo",
  REGRESSION: "Regressão",
  IMPROVEMENT: "Melhoria",
  NEUTRAL: "Neutra",
  UNKNOWN: "Indeterminado",
  CREATED: "Criada",
  UPDATED: "Atualizada",
  REACTIVATED: "Reativada",
  CRITICAL: "Crítica",
  HIGH: "Alta",
  MEDIUM: "Média",
  LOW: "Baixa",
  INFORMATIONAL: "Informativa",
  FULL_SYNC: "Sincronização completa",
  RECONCILIATION: "Reconciliação",
  REPROCESSING: "Reprocessamento",
  AVAILABLE: "Disponível",
  UNAVAILABLE: "Indisponível",
};
export function label(value: unknown): string {
  const key = String(value ?? "");
  return LABELS[key] ?? key;
}
@Component({
  selector: "dl-status",
  standalone: true,
  schemas: [CUSTOM_ELEMENTS_SCHEMA],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<fluent-badge appearance="tint" [color]="color()">{{
    display()
  }}</fluent-badge>`,
})
export class StatusComponent {
  public readonly value = input<unknown>("");
  public display(): string {
    return label(this.value()) || "—";
  }
  public color(): string {
    const value = String(this.value());
    if (["COMPLETED", "ACTIVE", "IMPROVEMENT", "AVAILABLE", "HEALTHY"].includes(value))
      return "success";
    if (["FAILED", "REGRESSION", "CRITICAL", "HIGH", "DELETED", "DEGRADED"].includes(value))
      return "danger";
    if (["PARTIALLY_COMPLETED", "MISSING", "MEDIUM", "UNKNOWN", "ATTENTION", "INCONCLUSIVE"].includes(value))
      return "warning";
    if (["RUNNING", "QUEUED"].includes(value)) return "brand";
    return "informative";
  }
}
@Component({
  selector: "dl-notice",
  standalone: true,
  imports: [ButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `@if (message()) {
    <div
      class="notice"
      [class.error]="kind() === 'error'"
      [attr.role]="kind() === 'error' ? 'alert' : 'status'"
    >
      <span>{{ message() }}</span>
      @if (retryable()) {
        <dl-button appearance="subtle" (pressed)="retry.emit()"
          >Tentar novamente</dl-button
        >
      }
    </div>
  }`,
})
export class NoticeComponent {
  public readonly message = input("");
  public readonly kind = input("error");
  public readonly retryable = input(false);
  public readonly retry = output<void>();
}
@Component({
  selector: "dl-json",
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<pre class="json-view" tabindex="0" [attr.aria-label]="label()">{{
    formatted()
  }}</pre>`,
})
export class JsonComponent {
  public readonly value = input<unknown>();
  public readonly label = input("Dados completos");
  public formatted(): string {
    return json(this.value());
  }
}
@Component({
  selector: "dl-loading",
  standalone: true,
  schemas: [CUSTOM_ELEMENTS_SCHEMA],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<div class="loading" role="status">
    <fluent-spinner size="small" aria-hidden="true"></fluent-spinner
    ><span>{{ label() }}</span>
  </div>`,
})
export class LoadingComponent {
  public readonly label = input("Carregando dados…");
}

@Component({
  selector: "dl-modal",
  standalone: true,
  imports: [ButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<dialog
    #dialog
    [class.modal-wide]="wide()"
    [attr.aria-labelledby]="titleId"
    (cancel)="cancel($event)"
  >
    <div class="modal-heading">
      <h2 [id]="titleId">{{ title() }}</h2>
      <dl-button appearance="subtle" (pressed)="closed.emit()"
        >Fechar</dl-button
      >
    </div>
    <ng-content />
  </dialog>`,
})
export class ModalComponent implements AfterViewInit, OnDestroy {
  public readonly title = input.required<string>();
  public readonly wide = input(false);
  public readonly closed = output<void>();
  public readonly titleId = "dialog-" + crypto.randomUUID();
  private readonly dialog =
    viewChild.required<ElementRef<HTMLDialogElement>>("dialog");
  private previousFocus: HTMLElement | null = null;
  public ngAfterViewInit(): void {
    this.previousFocus =
      document.activeElement instanceof HTMLElement
        ? document.activeElement
        : null;
    this.dialog().nativeElement.showModal();
  }
  public ngOnDestroy(): void {
    this.dialog().nativeElement.close();
    if (this.previousFocus?.isConnected) this.previousFocus.focus();
  }
  public cancel(event: Event): void {
    event.preventDefault();
    this.closed.emit();
  }
}

export interface Column {
  key: string;
  label: string;
  type?: "date" | "status" | "boolean" | "provider";
}
@Component({
  selector: "dl-table",
  standalone: true,
  imports: [DatePipe, StatusComponent, ProviderComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<div class="table-scroll">
    <table>
      <caption class="sr-only">
        {{
          caption()
        }}
      </caption>
      <thead>
        <tr>
          @for (c of columns(); track c.key) {
            <th scope="col">{{ c.label }}</th>
          }
        </tr>
      </thead>
      <tbody>
        @for (row of rows(); track row["id"] ?? $index) {
          <tr>
            @for (c of columns(); track c.key; let first = $first) {
              <td>
                @if (first && interactive()) {
                  <button
                    class="text-button cell-main"
                    (click)="selected.emit(row)"
                  >
                    {{ format(row[c.key]) }}
                  </button>
                } @else if (c.type === "date") {
                  {{ date(row[c.key]) | date: "dd/MM/yyyy HH:mm" }}
                } @else if (c.type === "provider") {
                  <dl-provider [value]="row[c.key]" />
                } @else if (c.type === "status") {
                  <dl-status [value]="row[c.key]" />
                } @else if (c.type === "boolean") {
                  <span class="boolean" [class.off]="!row[c.key]">{{
                    row[c.key] ? "Sim" : "Não"
                  }}</span>
                } @else {
                  <span [title]="format(row[c.key])">{{
                    format(row[c.key])
                  }}</span>
                }
              </td>
            }
          </tr>
        } @empty {
          <tr>
            <td [attr.colspan]="columns().length" class="empty-cell">
              <strong>{{ emptyTitle() }}</strong>
              <p>{{ emptyMessage() }}</p>
            </td>
          </tr>
        }
      </tbody>
    </table>
  </div>`,
})
export class TableComponent {
  public readonly rows = input<Row[]>([]);
  public readonly columns = input<Column[]>([]);
  public readonly caption = input("Resultados");
  public readonly interactive = input(false);
  public readonly selected = output<Row>();
  public readonly emptyTitle = input("Nenhum registro encontrado");
  public readonly emptyMessage = input(
    "Ajuste os filtros ou volte após uma nova coleta.",
  );
  public format(value: unknown): string {
    if (value === null || value === undefined || value === "") return "—";
    if (Array.isArray(value)) return value.join(", ");
    if (typeof value === "object") return JSON.stringify(value);
    return String(value);
  }
  public date(value: unknown): string | null {
    return value ? String(value) : null;
  }
}
