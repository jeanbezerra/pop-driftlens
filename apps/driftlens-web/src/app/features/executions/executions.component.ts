import {
  ChangeDetectionStrategy,
  Component,
  inject,
  signal,
} from "@angular/core";
import { DatePipe } from "@angular/common";
import { ActivatedRoute, RouterLink } from "@angular/router";
import { finalize } from "rxjs";
import { ApiService, errorMessage } from "../../core/api.service";
import { CatalogService } from "../../core/catalog.service";
import { Page, Row, text } from "../../core/models";
import { SessionService } from "../../core/session.service";
import {
  ButtonComponent,
  Column,
  JsonComponent,
  LoadingComponent,
  ModalComponent,
  NoticeComponent,
  StatusComponent,
  TableComponent,
} from "../../shared/ui";

@Component({
  selector: "dl-executions",
  standalone: true,
  imports: [
    RouterLink,
    ButtonComponent,
    JsonComponent,
    LoadingComponent,
    ModalComponent,
    NoticeComponent,
    StatusComponent,
    TableComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: ` <div class="page-heading">
      <div>
        <div class="breadcrumb">Operar / Execuções</div>
        <h1>Execuções</h1>
        <p>Acompanhe a fila, a completude e o resultado das sincronizações.</p>
      </div>
      <dl-button (pressed)="load()" [busy]="loading()"
        >Atualizar execuções</dl-button
      >
    </div>
    <dl-notice [message]="error()" /><dl-notice
      kind="info"
      [message]="message()"
    />
    <section class="panel">
      <div class="panel-heading">
        <h2>
          Histórico de execuções <span class="count">{{ rows().length }}</span>
        </h2>
        <span class="muted"
          >Selecione uma execução para acompanhar o progresso</span
        >
      </div>
      @if (loading() && !rows().length) {
        <dl-loading />
      } @else {
        <dl-table
          [rows]="rows()"
          [columns]="columns"
          [interactive]="true"
          (selected)="open($event)"
          caption="Histórico das execuções"
        />
      }
      @if (cursor()) {
        <div class="pagination">
          <dl-button (pressed)="load(false)" [busy]="loading()"
            >Mais execuções</dl-button
          >
        </div>
      }
    </section>
    @if (detail()) {
      <dl-modal
        title="Progresso da execução"
        (closed)="detail.set(null); confirmCancel.set(false)"
        ><div class="execution-heading">
          <code>{{ field("id") }}</code><dl-status
            [value]="detail()?.['status']"
          />
        </div>
        <div class="mini-metrics">
          <div>
            <span>Páginas</span><strong>{{ field("pages") }}</strong>
          </div>
          <div>
            <span>Processadas</span><strong>{{ field("processed") }}</strong>
          </div>
          <div>
            <span>Completude</span
            ><strong>{{
              detail()?.["complete"] ? "Completa" : "Em aberto"
            }}</strong>
          </div>
        </div>
        <dl-notice [message]="actionError()" />
        <div class="button-group">
          <dl-button (pressed)="refreshDetail()" [busy]="acting()"
            >Atualizar progresso</dl-button
          >
          @if (session.can("COLLECTION_WRITE")) {
            @if (detail()?.["domain"] === "KUBERNETES") { <a routerLink="/kubernetes" [queryParams]="{analysis: field('id')}">Abrir análise Kubernetes</a> }
            @if (!active()) {
              <dl-button
                appearance="primary"
                (pressed)="retry()"
                [busy]="acting()"
                >{{ detail()?.["domain"] === "KUBERNETES" ? "Executar nova coleta" : "Repetir / reprocessar" }}</dl-button
              >
            }
            @if (active()) {
              <dl-button
                (pressed)="confirmCancel.set(true)"
                [disabled]="acting()"
                >Cancelar execução</dl-button
              >
            }
          }
        </div>
        @if (confirmCancel()) {
          <div class="confirmation">
            <strong>Cancelar esta execução?</strong>
            <p>
              O cancelamento é cooperativo. O worker concluirá a etapa em
              andamento antes de interromper.
            </p>
            <div class="button-group">
              <dl-button
                appearance="primary"
                (pressed)="cancel()"
                [busy]="acting()"
                >Confirmar cancelamento</dl-button
              ><dl-button (pressed)="confirmCancel.set(false)"
                >Continuar execução</dl-button
              >
            </div>
          </div>
        }
        <details class="data-details">
          <summary>Dados completos e código de erro</summary>
          <dl-json [value]="detail()" /></details
      ></dl-modal>
    }`,
})
export class ExecutionsComponent {
  private readonly api = inject(ApiService);
  private readonly route = inject(ActivatedRoute);
  public readonly session = inject(SessionService);
  private readonly catalog = inject(CatalogService);
  public readonly rows = signal<Row[]>([]);
  public readonly cursor = signal<string | null>(null);
  public readonly detail = signal<Row | null>(null);
  public readonly loading = signal(false);
  public readonly acting = signal(false);
  public readonly confirmCancel = signal(false);
  public readonly error = signal("");
  public readonly actionError = signal("");
  public readonly message = signal("");
  public readonly columns: Column[] = [
    { key: "shortId", label: "Execução" },
    { key: "environmentName", label: "Ambiente" },
    { key: "mode", label: "Modo", type: "status" },
    { key: "status", label: "Situação", type: "status" },
    { key: "processed", label: "Processadas" },
    { key: "requested_at", label: "Solicitada", type: "date" },
  ];
  public constructor() {
    this.load();
    const id = this.route.snapshot.queryParamMap.get("id");
    if (id) this.read(id);
  }
  public load(reset = true): void {
    this.loading.set(true);
    this.error.set("");
    this.api
      .get<Page>("/collections/executions", {
        limit: 25,
        cursor: reset ? undefined : this.cursor(),
      })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (page) => {
          const rows = page.items.map((r) => ({
            ...r,
            shortId: text(r, "id").slice(0, 8),
            environmentName: this.catalog.environmentName(r["environment_id"]),
          }));
          this.rows.set(reset ? rows : [...this.rows(), ...rows]);
          this.cursor.set(page.nextCursor ?? null);
        },
        error: (error) => this.error.set(errorMessage(error)),
      });
  }
  public open(row: Row): void {
    this.actionError.set("");
    this.confirmCancel.set(false);
    this.read(text(row, "id"));
  }
  private read(id: string): void {
    this.api
      .get<Row>("/collections/executions/" + encodeURIComponent(id))
      .subscribe({
        next: (data) => this.detail.set(data),
        error: (error) => this.error.set(errorMessage(error)),
      });
  }
  public field(key: string): string {
    return text(this.detail(), key, "—");
  }
  public active(): boolean {
    return ["PENDING", "QUEUED", "RUNNING"].includes(this.field("status"));
  }
  public refreshDetail(): void {
    this.read(this.field("id"));
  }
  public retry(): void {
    this.acting.set(true);
    this.actionError.set("");
    this.api
      .post<{ executionId: string }>(
        "/collections/executions/" +
          encodeURIComponent(this.field("id")) +
          "/retry",
      )
      .pipe(finalize(() => this.acting.set(false)))
      .subscribe({
        next: (result) => {
          this.message.set("Nova execução solicitada.");
          this.read(result.executionId);
          this.load();
        },
        error: (error) => this.actionError.set(errorMessage(error)),
      });
  }
  public cancel(): void {
    this.acting.set(true);
    this.actionError.set("");
    this.api
      .post<void>(
        "/collections/executions/" +
          encodeURIComponent(this.field("id")) +
          "/cancel",
      )
      .pipe(finalize(() => this.acting.set(false)))
      .subscribe({
        next: () => {
          this.confirmCancel.set(false);
          this.message.set(
            "Cancelamento solicitado. Atualize para acompanhar a interrupção.",
          );
          this.refreshDetail();
          this.load();
        },
        error: (error) => this.actionError.set(errorMessage(error)),
      });
  }
}
