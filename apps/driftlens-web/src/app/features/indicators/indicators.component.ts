import {
  ChangeDetectionStrategy,
  Component,
  inject,
  signal,
} from "@angular/core";
import { FormsModule } from "@angular/forms";
import { forkJoin, finalize } from "rxjs";
import { ApiService, errorMessage } from "../../core/api.service";
import { CatalogService } from "../../core/catalog.service";
import { instant, localDate, Row, text } from "../../core/models";
import {
  ButtonComponent,
  Column,
  JsonComponent,
  LoadingComponent,
  ModalComponent,
  NoticeComponent,
  TableComponent,
} from "../../shared/ui";

@Component({
  selector: "dl-indicators",
  standalone: true,
  imports: [
    FormsModule,
    ButtonComponent,
    JsonComponent,
    LoadingComponent,
    ModalComponent,
    NoticeComponent,
    TableComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: ` <div class="page-heading">
      <div>
        <div class="breadcrumb">Analisar / Indicadores</div>
        <h1>Indicadores</h1>
        <p>
          Consulte fórmulas, qualidade dos dados e valores conhecidos ao longo
          do tempo.
        </p>
      </div>
      <dl-button (pressed)="load()" [busy]="loading()">Atualizar</dl-button>
    </div>
    <dl-notice [message]="error()" />
    <nav class="tabs" aria-label="Visões dos indicadores">
      <button
        [class.active]="view === 'scorecards'"
        [attr.aria-pressed]="view === 'scorecards'"
        (click)="view = 'scorecards'"
      >
        Scorecards</button
      ><button
        [class.active]="view === 'definitions'"
        [attr.aria-pressed]="view === 'definitions'"
        (click)="view = 'definitions'"
      >
        Catálogo e histórico
      </button>
    </nav>
    @if (view === "scorecards") {
      <form class="filter-panel inline-form" (ngSubmit)="loadScorecards()">
        <label class="field"
          >Conhecido até o instante<input
            type="datetime-local"
            name="scoreAt"
            [(ngModel)]="scoreAt" /></label
        ><dl-button type="submit">Consultar scorecards</dl-button>
      </form>
      <section class="panel">
        <div class="panel-heading">
          <h2>Últimos valores conhecidos</h2>
          <span class="muted"
            >Até 500 amostras · selecione para consultar o histórico</span
          >
        </div>
        @if (loading()) {
          <dl-loading />
        } @else {
          <dl-table
            [rows]="scorecards()"
            [columns]="scoreColumns"
            [interactive]="true"
            (selected)="openFromScorecard($event)"
            caption="Scorecards por ambiente e indicador"
            emptyTitle="Ainda não há amostras de indicadores"
            emptyMessage="As amostras são calculadas ao concluir uma coleta."
          />
        }
      </section>
    }
    @if (view === "definitions") {
      <section class="panel">
        <div class="panel-heading">
          <h2>Catálogo de indicadores</h2>
          <span class="muted">Fórmulas e unidades publicadas pelo serviço</span>
        </div>
        <dl-table
          [rows]="definitions()"
          [columns]="definitionColumns"
          [interactive]="true"
          (selected)="openHistory($event)"
          caption="Definições dos indicadores"
        />
      </section>
    }
    @if (selected()) {
      <dl-modal [title]="selectedName" (closed)="selected.set(null)"
        ><p class="muted">{{ selected()?.["definition"] }}</p>
        <p class="formula">
          {{ selected()?.["formula"] }} · {{ selected()?.["unit"] }}
        </p>
        <form class="form-stack" #historyForm="ngForm" (ngSubmit)="history()">
          <div class="form-grid">
            <label class="field"
              >Ambiente<select
                name="historyEnv"
                [(ngModel)]="historyEnvironment"
              >
                <option value="">Todos os autorizados</option>
                @for (env of catalog.environments(); track env["id"]) {
                  <option [value]="env['id']">{{ env["name"] }}</option>
                }
              </select></label
            ><label class="field"
              >Limite de amostras<input
                type="number"
                name="historyLimit"
                [(ngModel)]="historyLimit"
                min="1"
                max="500"
                required /></label
            ><label class="field"
              >Desde<input
                type="datetime-local"
                name="historyFrom"
                [(ngModel)]="historyFrom"
                required /></label
            ><label class="field"
              >Antes de<input
                type="datetime-local"
                name="historyTo"
                [(ngModel)]="historyTo"
                required
            /></label>
          </div>
          <dl-notice [message]="historyError()" /><dl-button
            appearance="primary"
            type="submit"
            [disabled]="historyForm.invalid || historyBusy()"
            [busy]="historyBusy()"
            >Consultar histórico</dl-button
          >
        </form>
        <p class="muted small">
          Os valores são apresentados com a qualidade reportada pelo serviço.
          Ausência de uma amostra não representa valor zero.
        </p>
        <dl-table
          [rows]="samples()"
          [columns]="historyColumns"
          [interactive]="true"
          (selected)="sample.set($event)"
          caption="Série histórica do indicador"
          emptyTitle="Nenhuma amostra no período consultado"
          emptyMessage="Escolha o ambiente e um intervalo com coletas concluídas."
        />
        @if (samples().length >= historyLimit) {
          <p class="notice">
            O limite da consulta foi atingido. Reduza o período para inspecionar
            todas as amostras.
          </p>
        }
        @if (sample()) {
          <details open class="data-details">
            <summary>Composição e dimensões da amostra</summary>
            <dl-json [value]="sample()" />
          </details>
        }
      </dl-modal>
    }`,
})
export class IndicatorsComponent {
  private readonly api = inject(ApiService);
  public readonly catalog = inject(CatalogService);
  public view = "scorecards";
  public scoreAt = "";
  public historyEnvironment = "";
  public historyFrom = localDate(new Date(Date.now() - 7 * 86400000));
  public historyTo = localDate();
  public historyLimit = 100;
  public selectedName = "";
  public readonly definitions = signal<Row[]>([]);
  public readonly scorecards = signal<Row[]>([]);
  public readonly selected = signal<Row | null>(null);
  public readonly samples = signal<Row[]>([]);
  public readonly sample = signal<Row | null>(null);
  public readonly loading = signal(false);
  public readonly historyBusy = signal(false);
  public readonly error = signal("");
  public readonly historyError = signal("");
  public readonly definitionColumns: Column[] = [
    { key: "name", label: "Indicador" },
    { key: "formula", label: "Fórmula" },
    { key: "unit", label: "Unidade" },
    { key: "desired_direction", label: "Direção desejada" },
  ];
  public readonly scoreColumns: Column[] = [
    { key: "indicatorName", label: "Indicador" },
    { key: "environmentName", label: "Ambiente" },
    { key: "domain", label: "Domínio" },
    { key: "value", label: "Valor" },
    { key: "quality", label: "Qualidade" },
    { key: "reference_at", label: "Referência", type: "date" },
  ];
  public readonly historyColumns: Column[] = [
    { key: "reference_at", label: "Referência" },
    { key: "environmentName", label: "Ambiente" },
    { key: "value", label: "Valor" },
    { key: "numerator", label: "Numerador" },
    { key: "denominator", label: "Denominador" },
    { key: "quality", label: "Qualidade" },
  ];
  public constructor() {
    this.load();
  }
  public load(): void {
    this.loading.set(true);
    this.error.set("");
    forkJoin({
      definitions: this.api.get<Row[]>("/indicators"),
      scores: this.api.get<Row[]>("/scorecards"),
    })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (data) => {
          this.definitions.set(data.definitions);
          this.scorecards.set(this.decorate(data.scores));
        },
        error: (error) => this.error.set(errorMessage(error)),
      });
  }
  private decorate(rows: Row[]): Row[] {
    return rows.map((row) => ({
      ...row,
      environmentName: this.catalog.environmentName(row["environment_id"]),
      indicatorName:
        this.definitions().find((d) => d["id"] === row["indicator_id"])?.[
          "name"
        ] ?? row["indicator_id"],
    }));
  }
  public loadScorecards(): void {
    try {
      this.loading.set(true);
      this.error.set("");
      this.api
        .get<Row[]>("/scorecards", { at: instant(this.scoreAt) })
        .pipe(finalize(() => this.loading.set(false)))
        .subscribe({
          next: (rows) => this.scorecards.set(this.decorate(rows)),
          error: (error) => this.error.set(errorMessage(error)),
        });
    } catch (error) {
      this.loading.set(false);
      this.error.set(errorMessage(error));
    }
  }
  public openFromScorecard(row: Row): void {
    const definition = this.definitions().find(
      (d) => d["id"] === row["indicator_id"],
    );
    if (definition) {
      this.historyEnvironment = text(row, "environment_id");
      this.openHistory(definition);
    }
  }
  public openHistory(row: Row): void {
    this.selected.set(row);
    this.selectedName = text(row, "name");
    this.samples.set([]);
    this.sample.set(null);
    this.historyError.set("");
    this.history();
  }
  public history(): void {
    try {
      const from = instant(this.historyFrom);
      const to = instant(this.historyTo);
      if (!from || !to || from >= to)
        throw new Error(
          "Informe um período válido, com o início anterior ao fim.",
        );
      this.historyBusy.set(true);
      this.historyError.set("");
      this.api
        .get<Row[]>(
          "/indicators/" +
            encodeURIComponent(text(this.selected(), "id")) +
            "/history",
          {
            from,
            to,
            environment: this.historyEnvironment,
            limit: this.historyLimit,
          },
        )
        .pipe(finalize(() => this.historyBusy.set(false)))
        .subscribe({
          next: (rows) => {
            this.samples.set(this.decorate(rows));
            this.sample.set(null);
          },
          error: (error) => this.historyError.set(errorMessage(error)),
        });
    } catch (error) {
      this.historyError.set(errorMessage(error));
    }
  }
}
