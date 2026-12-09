import {
  ChangeDetectionStrategy,
  Component,
  inject,
  signal,
} from "@angular/core";
import { FormsModule } from "@angular/forms";
import { ActivatedRoute, RouterLink } from "@angular/router";
import { takeUntilDestroyed } from "@angular/core/rxjs-interop";
import { finalize } from "rxjs";
import { ApiService, errorMessage } from "../../core/api.service";
import { CatalogService } from "../../core/catalog.service";
import {
  DOMAIN_LABELS,
  entityName,
  instant,
  Page,
  Query,
  Row,
  text,
} from "../../core/models";
import { ProviderComponent } from "../../shared/provider.component";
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
  selector: "dl-entity",
  standalone: true,
  imports: [
    FormsModule,
    ProviderComponent,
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
        <div class="breadcrumb">
          <a routerLink="/inventario">Inventário</a> / Detalhe da entidade
        </div>
        <h1>{{ name() }}</h1>
        @if (entity()) {
          <div class="entity-provider">
            <dl-provider [value]="entity()?.['provider_id']" />
          </div>
        }
        <p>
          {{ domainLabels[value("domain")] || value("domain") }} ·
          {{ catalog.environmentName(entity()?.["environment_id"]) }}
        </p>
      </div>
      <div class="button-group">
        @if (session.can("DELETION_CONFIRM")) {
          <dl-button (pressed)="showDeletion.set(true)"
            >Confirmar exclusão lógica</dl-button
          >
        }
        <dl-button (pressed)="loadEntity()">Atualizar</dl-button>
      </div>
    </div>
    <dl-notice [message]="error()" /><dl-notice
      kind="info"
      [message]="message()"
    />
    @if (entity()) {
      <section class="entity-summary panel">
        <div>
          <span>ID externo</span><strong>{{ value("external_id") }}</strong>
        </div>
        <div>
          <span>Estado operacional atual</span
          ><dl-status
            [value]="
              entity()?.['state'] ?? entity()?.['current_observation_state']
            "
          />
        </div>
        <div>
          <span>Versão atual</span><strong>{{ value("version") }}</strong>
        </div>
        <div>
          <span>Identificador</span><code>{{ id() }}</code>
        </div>
      </section>
    }
    <nav class="tabs" aria-label="Visões da entidade">
      @for (item of tabs; track item.key) {
        <button
          [class.active]="tab() === item.key"
          [attr.aria-pressed]="tab() === item.key"
          (click)="selectTab(item.key)"
        >
          {{ item.label }}
        </button>
      }
    </nav>
    @if (loading()) {
      <dl-loading />
    }
    @if (tab() === "current") {
      <section class="panel section-content">
        <div class="panel-heading"><h2>Estado estrutural conhecido</h2></div>
        <form class="inline-form" (ngSubmit)="historicalState()">
          <label class="field"
            >Consultar em um instante<input
              type="datetime-local"
              name="stateAt"
              [(ngModel)]="stateAt"
              required /></label
          ><dl-button type="submit" [disabled]="!stateAt"
            >Consultar estado</dl-button
          >
        </form>
        <p class="muted small">
          O estado histórico representa o conhecimento observado. O estado
          operacional atual é exibido separadamente.
        </p>
        <dl-json [value]="stateResult() ?? entity()" />
      </section>
    }
    @if (tab() === "versions") {
      <section class="panel">
        <div class="panel-heading">
          <h2>Versões preservadas</h2>
          <span class="muted">Selecione uma versão para ver o snapshot</span>
        </div>
        <dl-table
          [rows]="rows()"
          [columns]="versionColumns"
          [interactive]="true"
          (selected)="readVersion($event)"
          caption="Histórico de versões"
        />
        @if (rows().length && rows().length % 25 === 0) {
          <div class="pagination">
            <dl-button (pressed)="loadTab(false)">Mais versões</dl-button>
          </div>
        }
      </section>
    }
    @if (tab() === "relationships") {
      <section class="panel">
        <div class="panel-heading"><h2>Relacionamentos</h2></div>
        <form class="inline-form padded" (ngSubmit)="loadTab()">
          <label class="field"
            >Topologia no instante<input
              type="datetime-local"
              name="relationshipsAt"
              [(ngModel)]="relationshipAt" /></label
          ><dl-button type="submit">Aplicar instante</dl-button>
        </form>
        <dl-table
          [rows]="rows()"
          [columns]="relationshipColumns"
          caption="Relacionamentos da entidade"
        />
        @if (cursor()) {
          <div class="pagination">
            <dl-button (pressed)="loadTab(false)"
              >Mais relacionamentos</dl-button
            >
          </div>
        }
      </section>
    }
    @if (tab() === "timeline" || tab() === "changes") {
      <section class="panel">
        <div class="panel-heading">
          <h2>
            {{
              tab() === "timeline" ? "Linha do tempo" : "Alterações da entidade"
            }}
          </h2>
          <span class="muted">Ordenação por identificador</span>
        </div>
        <dl-table
          [rows]="rows()"
          [columns]="changeColumns"
          [interactive]="true"
          (selected)="readChange($event)"
          caption="Eventos da entidade"
        />
        @if (cursor()) {
          <div class="pagination">
            <dl-button (pressed)="loadTab(false)">Mais eventos</dl-button>
          </div>
        }
      </section>
    }
    @if (tab() === "compare") {
      <section class="panel section-content">
        <h2>Comparar snapshots</h2>
        <form class="form-stack" (ngSubmit)="compare()">
          <label class="field"
            >Comparar por<select name="compareMode" [(ngModel)]="compareMode">
              <option value="versions">Número da versão</option>
              <option value="dates">Instante observado</option>
            </select></label
          >
          <div class="form-grid">
            @if (compareMode === "versions") {
              <label class="field"
                >Versão de origem<input
                  type="number"
                  name="fromVersion"
                  [(ngModel)]="fromVersion"
                  min="1"
                  required /></label
              ><label class="field"
                >Versão de destino<input
                  type="number"
                  name="toVersion"
                  [(ngModel)]="toVersion"
                  min="1"
                  required
              /></label>
            } @else {
              <label class="field"
                >Instante de origem<input
                  type="datetime-local"
                  name="fromDate"
                  [(ngModel)]="fromDate"
                  required /></label
              ><label class="field"
                >Instante de destino<input
                  type="datetime-local"
                  name="toDate"
                  [(ngModel)]="toDate"
                  required
              /></label>
            }
          </div>
          <dl-button appearance="primary" type="submit" [busy]="loading()"
            >Comparar</dl-button
          >
        </form>
        @if (comparison()) {
          <h3>Diferenças identificadas</h3>
          <dl-json
            [value]="comparison()?.['patch']"
            label="JSON Patch da comparação"
          />
          <div class="comparison-grid">
            <div>
              <h3>Origem</h3>
              <dl-json [value]="comparison()?.['from']" />
            </div>
            <div>
              <h3>Destino</h3>
              <dl-json [value]="comparison()?.['to']" />
            </div>
          </div>
        }
      </section>
    }
    @if (detail()) {
      <dl-modal title="Snapshot e contexto" (closed)="detail.set(null)"
        ><dl-json [value]="detail()"
      /></dl-modal>
    }
    @if (showDeletion()) {
      <dl-modal
        title="Confirmar exclusão lógica"
        (closed)="showDeletion.set(false)"
        ><form class="form-stack" (ngSubmit)="confirmDeletion()">
          <p>
            Confirme somente após investigar a ausência da entidade. O serviço
            valida a tolerância e o número mínimo de ausências. O histórico será
            preservado.
          </p>
          <label class="field"
            >Motivo da confirmação<textarea
              name="deletionReason"
              [(ngModel)]="deletionReason"
              maxlength="500"
              required
              rows="4"
            ></textarea></label
          ><dl-notice [message]="deletionError()" /><dl-button
            appearance="primary"
            type="submit"
            [disabled]="!deletionReason.trim() || deleting()"
            [busy]="deleting()"
            >Confirmar exclusão lógica</dl-button
          >
        </form></dl-modal
      >
    }`,
})
export class EntityComponent {
  private readonly api = inject(ApiService);
  private readonly route = inject(ActivatedRoute);
  public readonly catalog = inject(CatalogService);
  public readonly session = inject(SessionService);
  public readonly domainLabels = DOMAIN_LABELS;
  public readonly id = signal("");
  public readonly entity = signal<Row | null>(null);
  public readonly tab = signal("current");
  public readonly loading = signal(false);
  public readonly error = signal("");
  public readonly message = signal("");
  public readonly rows = signal<Row[]>([]);
  public readonly cursor = signal<string | null>(null);
  public readonly detail = signal<Row | null>(null);
  public readonly stateResult = signal<Row | null>(null);
  public readonly comparison = signal<Row | null>(null);
  public readonly showDeletion = signal(false);
  public readonly deleting = signal(false);
  public readonly deletionError = signal("");
  public stateAt = "";
  public relationshipAt = "";
  private activeRelationshipAt: string | undefined;
  public compareMode = "versions";
  public fromVersion = 1;
  public toVersion = 2;
  public fromDate = "";
  public toDate = "";
  public deletionReason = "";
  public readonly tabs = [
    { key: "current", label: "Dados atuais" },
    { key: "versions", label: "Versões" },
    { key: "relationships", label: "Relacionamentos" },
    { key: "timeline", label: "Linha do tempo" },
    { key: "changes", label: "Alterações" },
    { key: "compare", label: "Comparar" },
  ];
  public readonly versionColumns: Column[] = [
    { key: "version", label: "Versão" },
    { key: "valid_from", label: "Conhecida desde", type: "date" },
    { key: "valid_to", label: "Conhecida até", type: "date" },
    { key: "normalizer_version", label: "Normalizador" },
    { key: "deleted", label: "Excluída", type: "boolean" },
  ];
  public readonly relationshipColumns: Column[] = [
    { key: "target_external_id", label: "Destino" },
    { key: "target_domain", label: "Domínio" },
    { key: "type", label: "Relação" },
    { key: "origin", label: "Origem" },
    { key: "valid_from", label: "Conhecida desde", type: "date" },
  ];
  public readonly changeColumns: Column[] = [
    { key: "operation", label: "Operação" },
    { key: "detected_at", label: "Observada em", type: "date" },
    { key: "subject_type", label: "Objeto" },
    { key: "technical", label: "Técnica", type: "boolean" },
  ];
  public constructor() {
    this.route.paramMap.pipe(takeUntilDestroyed()).subscribe((params) => {
      this.id.set(params.get("id") ?? "");
      this.entity.set(null);
      this.stateResult.set(null);
      this.rows.set([]);
      this.tab.set("current");
      this.cursor.set(null);
      this.comparison.set(null);
      this.detail.set(null);
      this.loadEntity();
    });
  }
  private base(): string {
    return "/entities/" + encodeURIComponent(this.id());
  }
  public value(key: string): string {
    return text(this.entity(), key, "—");
  }
  public name(): string {
    return this.entity() ? entityName(this.entity()!) : "Detalhe da entidade";
  }
  public loadEntity(): void {
    this.loading.set(true);
    this.error.set("");
    this.api
      .get<Row>(this.base())
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (row) => this.entity.set(row),
        error: (error) => this.error.set(errorMessage(error)),
      });
  }
  public selectTab(tab: string): void {
    this.tab.set(tab);
    this.rows.set([]);
    this.cursor.set(null);
    this.error.set("");
    if (!["current", "compare"].includes(tab)) this.loadTab();
  }
  public loadTab(reset = true): void {
    try {
      const tab = this.tab();
      this.loading.set(true);
      this.error.set("");
      const query: Query = { limit: 25 };
      if (tab === "versions") {
        query["afterVersion"] = reset
          ? 0
          : Math.max(0, ...this.rows().map((r) => Number(r["version"])));
      } else {
        query["cursor"] = reset ? undefined : this.cursor();
      }
      if (tab === "relationships") {
        if (reset) this.activeRelationshipAt = instant(this.relationshipAt);
        query["at"] = this.activeRelationshipAt;
      }
      this.api
        .get<Page | Row[]>(this.base() + "/" + tab, query)
        .pipe(finalize(() => this.loading.set(false)))
        .subscribe({
          next: (result) => {
            if (tab !== this.tab()) return;
            const data = Array.isArray(result) ? result : result.items;
            this.rows.set(reset ? data : [...this.rows(), ...data]);
            this.cursor.set(
              Array.isArray(result) ? null : (result.nextCursor ?? null),
            );
          },
          error: (error) => this.error.set(errorMessage(error)),
        });
    } catch (error) {
      this.loading.set(false);
      this.error.set(errorMessage(error));
    }
  }
  public readVersion(row: Row): void {
    this.api
      .get<Row>(this.base() + "/versions/" + Number(row["version"]))
      .subscribe({
        next: (data) => this.detail.set(data),
        error: (error) => this.error.set(errorMessage(error)),
      });
  }
  public readChange(row: Row): void {
    this.api
      .get<Row>("/changes/" + encodeURIComponent(text(row, "id")))
      .subscribe({
        next: (data) => this.detail.set(data),
        error: (error) => this.error.set(errorMessage(error)),
      });
  }
  public historicalState(): void {
    try {
      this.api
        .get<Row>(this.base() + "/state", { at: instant(this.stateAt) })
        .subscribe({
          next: (data) => this.stateResult.set(data),
          error: (error) => this.error.set(errorMessage(error)),
        });
    } catch (error) {
      this.error.set(errorMessage(error));
    }
  }
  public compare(): void {
    try {
      const query =
        this.compareMode === "versions"
          ? { fromVersion: this.fromVersion, toVersion: this.toVersion }
          : { fromDate: instant(this.fromDate), toDate: instant(this.toDate) };
      if (this.compareMode === "dates" && (!this.fromDate || !this.toDate))
        throw new Error("Informe os dois instantes da comparação.");
      this.loading.set(true);
      this.api
        .get<Row>(this.base() + "/compare", query)
        .pipe(finalize(() => this.loading.set(false)))
        .subscribe({
          next: (data) => this.comparison.set(data),
          error: (error) => this.error.set(errorMessage(error)),
        });
    } catch (error) {
      this.error.set(errorMessage(error));
    }
  }
  public confirmDeletion(): void {
    this.deleting.set(true);
    this.deletionError.set("");
    this.api
      .post<void>(this.base() + "/deletion-confirmations", {
        reason: this.deletionReason.trim(),
      })
      .pipe(finalize(() => this.deleting.set(false)))
      .subscribe({
        next: () => {
          this.showDeletion.set(false);
          this.message.set(
            "Exclusão lógica confirmada. O histórico foi preservado.",
          );
          this.loadEntity();
        },
        error: (error) => this.deletionError.set(errorMessage(error)),
      });
  }
}
