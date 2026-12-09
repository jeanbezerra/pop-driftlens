import {
  ChangeDetectionStrategy,
  Component,
  inject,
  signal,
} from "@angular/core";
import { FormsModule } from "@angular/forms";
import { RouterLink } from "@angular/router";
import { finalize } from "rxjs";
import { ApiService, errorMessage } from "../../core/api.service";
import { Page, Row, text } from "../../core/models";
import { SessionService } from "../../core/session.service";
import {
  ButtonComponent,
  Column,
  InputComponent,
  JsonComponent,
  LoadingComponent,
  ModalComponent,
  NoticeComponent,
  TableComponent,
} from "../../shared/ui";

@Component({
  selector: "dl-assessments",
  standalone: true,
  imports: [
    FormsModule,
    RouterLink,
    ButtonComponent,
    InputComponent,
    JsonComponent,
    LoadingComponent,
    ModalComponent,
    NoticeComponent,
    TableComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: ` <div class="page-heading">
      <div>
        <div class="breadcrumb">Operar / Avaliações</div>
        <h1>Avaliações</h1>
        <p>
          Entenda regressões, melhorias e resultados das regras aplicadas às
          mudanças.
        </p>
      </div>
      <div class="button-group">
        <dl-button (pressed)="load()" [busy]="loading()">Atualizar</dl-button>
        @if (session.can("ASSESSMENT_MANAGE")) {
          <dl-button (pressed)="showReprocess.set(true)"
            >Reavaliar histórico</dl-button
          >
        }
      </div>
    </div>
    <nav class="tabs" aria-label="Tipo de avaliação">
      @for (item of tabs; track item.path) {
        <button
          [class.active]="endpoint === item.path"
          [attr.aria-pressed]="endpoint === item.path"
          (click)="endpoint = item.path; load()"
        >
          {{ item.label }}
        </button>
      }
    </nav>
    @if (endpoint === "/assessments") {
      <form class="filter-panel inline-form" (ngSubmit)="load()">
        <label class="field"
          >Classificação<select
            name="classification"
            [(ngModel)]="classification"
          >
            <option value="">Todas</option>
            <option value="REGRESSION">Regressão</option>
            <option value="IMPROVEMENT">Melhoria</option>
            <option value="NEUTRAL">Neutra</option>
            <option value="UNKNOWN">Indeterminada</option>
          </select></label
        ><dl-button type="submit">Aplicar filtro</dl-button>
      </form>
    }
    <dl-notice [message]="error()" /><dl-notice
      kind="info"
      [message]="message()"
    />
    <section class="panel">
      <div class="panel-heading">
        <h2>
          Resultados <span class="count">{{ rows().length }}</span>
        </h2>
        <a routerLink="/regras">Consultar regras de avaliação</a>
      </div>
      @if (loading() && !rows().length) {
        <dl-loading />
      } @else {
        <dl-table
          [rows]="rows()"
          [columns]="columns"
          [interactive]="true"
          (selected)="open($event)"
          caption="Resultados de avaliação"
          emptyTitle="Nenhuma avaliação encontrada"
          emptyMessage="As avaliações são produzidas pelas regras após as coletas identificarem alterações."
        />
      }
      @if (cursor()) {
        <div class="pagination">
          <dl-button (pressed)="load(false)" [busy]="loading()"
            >Mais resultados</dl-button
          >
        </div>
      }
    </section>
    @if (selected()) {
      <dl-modal title="Contexto da avaliação" (closed)="selected.set(null)"
        ><h3>Resultado e justificativa</h3>
        <dl-json [value]="selected()" />
        <h3>Alteração avaliada</h3>
        <dl-json [value]="change()"
      /></dl-modal>
    }
    @if (showReprocess()) {
      <dl-modal title="Reavaliar histórico" (closed)="showReprocess.set(false)"
        ><form class="form-stack" (ngSubmit)="reprocess()">
          <p>
            Crie uma nova rodada de avaliação com as regras atuais. Os
            resultados anteriores são preservados.
          </p>
          <dl-input
            label="Após o identificador (opcional)"
            name="after"
            [(ngModel)]="after"
            hint="Use o cursor para continuar uma reavaliação por páginas."
          /><label class="field"
            >Limite da página<input
              type="number"
              name="reprocessLimit"
              [(ngModel)]="reprocessLimit"
              min="1"
              max="1000"
              required /></label
          ><dl-notice [message]="actionError()" /><dl-button
            appearance="primary"
            type="submit"
            [busy]="acting()"
            >Solicitar reavaliação</dl-button
          >
        </form></dl-modal
      >
    }`,
})
export class AssessmentsComponent {
  private readonly api = inject(ApiService);
  public readonly session = inject(SessionService);
  public endpoint = "/assessments";
  public classification = "";
  private activeClassification = "";
  public after = "";
  public reprocessLimit = 100;
  public readonly tabs = [
    { path: "/assessments", label: "Todas as avaliações" },
    { path: "/regressions", label: "Regressões" },
    { path: "/improvements", label: "Melhorias" },
  ];
  public readonly rows = signal<Row[]>([]);
  public readonly cursor = signal<string | null>(null);
  public readonly loading = signal(false);
  public readonly acting = signal(false);
  public readonly error = signal("");
  public readonly message = signal("");
  public readonly actionError = signal("");
  public readonly selected = signal<Row | null>(null);
  public readonly change = signal<Row | null>(null);
  public readonly showReprocess = signal(false);
  public readonly columns: Column[] = [
    { key: "shortId", label: "Avaliação" },
    { key: "classification", label: "Classificação", type: "status" },
    { key: "criticality", label: "Criticidade", type: "status" },
    { key: "reason", label: "Justificativa" },
    { key: "assessed_at", label: "Avaliada em", type: "date" },
  ];
  public constructor() {
    this.load();
  }
  public load(reset = true): void {
    const endpoint = this.endpoint;
    if (reset)
      this.activeClassification =
        endpoint === "/assessments" ? this.classification : "";
    this.loading.set(true);
    this.error.set("");
    this.api
      .get<Page>(endpoint, {
        limit: 25,
        classification: this.activeClassification,
        cursor: reset ? undefined : this.cursor(),
      })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (page) => {
          if (endpoint !== this.endpoint) return;
          const rows = page.items.map((r) => ({
            ...r,
            shortId: text(r, "id").slice(0, 8),
          }));
          this.rows.set(reset ? rows : [...this.rows(), ...rows]);
          this.cursor.set(page.nextCursor ?? null);
        },
        error: (error) => this.error.set(errorMessage(error)),
      });
  }
  public open(row: Row): void {
    this.change.set(null);
    this.selected.set(row);
    this.api
      .get<Row>("/changes/" + encodeURIComponent(text(row, "change_id")))
      .subscribe({
        next: (change) => this.change.set(change),
        error: (error) => this.error.set(errorMessage(error)),
      });
  }
  public reprocess(): void {
    this.acting.set(true);
    this.actionError.set("");
    this.api
      .reprocess(this.after.trim() || undefined, this.reprocessLimit)
      .pipe(finalize(() => this.acting.set(false)))
      .subscribe({
        next: (result) => {
          this.showReprocess.set(false);
          this.message.set(
            "Reavaliação solicitada. Identificador da rodada: " + result.runId,
          );
        },
        error: (error) => this.actionError.set(errorMessage(error)),
      });
  }
}
