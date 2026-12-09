import {
  ChangeDetectionStrategy,
  Component,
  inject,
  signal,
} from "@angular/core";
import { FormsModule } from "@angular/forms";
import { ActivatedRoute, Router, RouterLink } from "@angular/router";
import { finalize } from "rxjs";
import { ApiService, errorMessage } from "../../core/api.service";
import { CatalogService } from "../../core/catalog.service";
import {
  DOMAIN_LABELS,
  DOMAINS,
  entityName,
  instant,
  Page,
  Query,
  Row,
  text,
} from "../../core/models";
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
import { DEFAULT_PROVIDERS, providerBrand } from "../../core/providers";
import { IconComponent } from "../../shared/icon.component";

@Component({
  selector: "dl-inventory",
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
    IconComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: ` <div class="page-heading">
      <div>
        <div class="breadcrumb">
          Explorar / {{ changesMode ? "Alterações" : "Inventário" }}
        </div>
        <h1>{{ changesMode ? "Alterações" : "Inventário" }}</h1>
        <p>
          {{
            changesMode
              ? "Entenda o que mudou, quando foi observado e em qual contexto."
              : "Explore as entidades conhecidas nos ambientes que você pode acessar."
          }}
        </p>
      </div>
      <div class="button-group">
        @if (!changesMode) {
          <dl-button (pressed)="showCompare.set(true)"
            >Comparar domínio</dl-button
          >
        }
        <dl-button (pressed)="load()" [busy]="busy()"
          ><dl-icon name="sync" /> Atualizar</dl-button
        >
      </div>
    </div>
    <form class="filter-panel" (ngSubmit)="load()">
      <div class="filter-grid">
        <label class="field"
          >Ambiente<select name="environment" [(ngModel)]="filters.environment">
            <option value="">Todos os autorizados</option>
            @for (env of catalog.environments(); track env["id"]) {
              <option [value]="env['id']">{{ env["name"] }}</option>
            }
          </select></label
        ><label class="field"
          >Domínio<select name="domain" [(ngModel)]="filters.domain">
            <option value="">Todos os domínios</option>
            @for (domain of domains; track domain) {
              <option [value]="domain">{{ domainLabels[domain] }}</option>
            }
          </select></label
        ><dl-input
          label="ID externo (exato)"
          name="externalId"
          [(ngModel)]="filters.externalId"
          placeholder="Ex.: HOST-…"
        />
        @if (changesMode) {
          <label class="field"
            >Operação<select name="operation" [(ngModel)]="filters.operation">
              <option value="">Todas</option>
              @for (op of operations; track op) {
                <option [value]="op">{{ op }}</option>
              }
            </select></label
          >
        } @else {
          <label class="field"
            >Inventário no instante<input
              type="datetime-local"
              name="at"
              [(ngModel)]="filters.at"
          /></label>
        }
      </div>
      <details class="advanced-filters">
        <summary>Mais filtros</summary>
        <div class="filter-grid">
          <label class="field"
            >Provedor
            <div class="provider-select">
              @if (brand(filters.provider); as provider) {
                <img [src]="provider.logo" alt="" width="20" height="20" />
              }
              <select
                name="provider"
                [(ngModel)]="filters.provider"
                [class.has-provider-logo]="!!brand(filters.provider)"
              >
                <option value="">Todos os provedores</option>
                @for (provider of providers; track provider.id) {
                  <option [value]="provider.id">{{ provider.name }}</option>
                }
              </select>
            </div></label
          ><dl-input
            label="Tag"
            name="tag"
            [(ngModel)]="filters.tag"
          /><dl-input
            label="Responsabilidade"
            name="ownership"
            [(ngModel)]="filters.ownership"
          /><label class="field"
            >Criticidade<select
              name="criticality"
              [(ngModel)]="filters.criticality"
            >
              <option value="">Todas</option>
              @for (level of criticalities; track level) {
                <option [value]="level">{{ level }}</option>
              }
            </select></label
          >
          @if (changesMode) {
            <label class="field"
              >Observada desde<input
                type="datetime-local"
                name="from"
                [(ngModel)]="filters.from" /></label
            ><label class="field"
              >Observada antes de<input
                type="datetime-local"
                name="to"
                [(ngModel)]="filters.to"
            /></label>
          }
        </div>
      </details>
      <div class="filter-actions">
        <span
          >Até {{ limit }} registros por página · paginação por
          identificador</span
        ><dl-button appearance="primary" type="submit" [busy]="busy()"
          >Aplicar filtros</dl-button
        >
      </div>
    </form>
    <dl-notice [message]="error()" />
    <section class="panel">
      <div class="panel-heading">
        <h2>
          {{ changesMode ? "Histórico de alterações" : "Entidades" }}
          <span class="count">{{ rows().length }}</span>
        </h2>
        <span class="muted">{{
          changesMode
            ? "Selecione uma alteração para ver o detalhe"
            : "Selecione uma entidade para explorar seu histórico"
        }}</span>
      </div>
      @if (busy() && !rows().length) {
        <dl-loading />
      } @else {
        <dl-table
          [rows]="rows()"
          [columns]="columns"
          [interactive]="true"
          (selected)="open($event)"
          [caption]="
            changesMode ? 'Alterações encontradas' : 'Inventário de entidades'
          "
        />
      }
      @if (cursor()) {
        <div class="pagination">
          <dl-button (pressed)="load(false)" [busy]="busy()"
            >Carregar próxima página</dl-button
          >
        </div>
      }
    </section>
    @if (selected()) {
      <dl-modal title="Detalhe da alteração" (closed)="selected.set(null)"
        ><dl-json [value]="selected()" />
        @if (selected()?.["entity_id"]) {
          <a
            class="primary-link"
            [routerLink]="['/inventario', selected()?.['entity_id']]"
            >Abrir entidade</a
          >
        }
      </dl-modal>
    }
    @if (showCompare()) {
      <dl-modal
        title="Comparar estados de um domínio"
        (closed)="showCompare.set(false)"
        ><form class="form-stack" #compareForm="ngForm" (ngSubmit)="compare()">
          <p class="muted">
            Compare duas observações históricas do mesmo domínio.
          </p>
          <label class="field"
            >Domínio<select
              name="compareDomain"
              [(ngModel)]="compareDomain"
              required
            >
              @for (domain of domains; track domain) {
                <option [value]="domain">{{ domainLabels[domain] }}</option>
              }
            </select></label
          >
          <div class="form-grid">
            <label class="field"
              >De<input
                type="datetime-local"
                name="compareFrom"
                [(ngModel)]="compareFrom"
                required /></label
            ><label class="field"
              >Até<input
                type="datetime-local"
                name="compareTo"
                [(ngModel)]="compareTo"
                required
            /></label>
          </div>
          <dl-notice [message]="compareError()" /><dl-button
            appearance="primary"
            type="submit"
            [disabled]="compareForm.invalid || comparing()"
            [busy]="comparing()"
            >Comparar estados</dl-button
          >
        </form>
        @if (compareResult()) {
          <dl-json
            [value]="compareResult()?.items"
            label="Comparação do domínio"
          />
          @if (compareResult()?.nextCursor) {
            <dl-button (pressed)="compare(false)" [busy]="comparing()"
              >Próxima página da comparação</dl-button
            >
          }
        }
      </dl-modal>
    }`,
})
export class InventoryComponent {
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  public readonly catalog = inject(CatalogService);
  public readonly providers = DEFAULT_PROVIDERS;
  public readonly brand = providerBrand;
  public readonly changesMode = this.route.snapshot.data["changes"] === true;
  public readonly domains = DOMAINS;
  public readonly domainLabels = DOMAIN_LABELS;
  public readonly criticalities = [
    "INFORMATIONAL",
    "LOW",
    "MEDIUM",
    "HIGH",
    "CRITICAL",
  ];
  public readonly operations = [
    "CREATED",
    "UPDATED",
    "MISSING",
    "DELETED",
    "REACTIVATED",
  ];
  public readonly limit = 25;
  public filters = {
    environment: this.route.snapshot.queryParamMap.get("environment") ?? "",
    domain: this.route.snapshot.queryParamMap.get("domain") ?? "",
    externalId: this.route.snapshot.queryParamMap.get("externalId") ?? "",
    provider: "",
    tag: "",
    ownership: "",
    criticality: "",
    operation: "",
    from: "",
    to: "",
    at: "",
  };
  public readonly rows = signal<Row[]>([]);
  public readonly cursor = signal<string | null>(null);
  public readonly busy = signal(false);
  public readonly error = signal("");
  public readonly selected = signal<Row | null>(null);
  public readonly showCompare = signal(false);
  public readonly compareResult = signal<Page | null>(null);
  public readonly comparing = signal(false);
  public readonly compareError = signal("");
  public compareDomain = "HOST";
  public compareFrom = "";
  public compareTo = "";
  private activeQuery: Query = {};
  private endpoint = "";
  private activeComparison: Query = {};
  private comparisonDomain = "HOST";
  public readonly columns: Column[] = this.changesMode
    ? [
        { key: "operation", label: "Operação" },
        { key: "entityLabel", label: "Entidade" },
        { key: "domainLabel", label: "Domínio" },
        { key: "detected_at", label: "Observada em", type: "date" },
        { key: "technical", label: "Técnica", type: "boolean" },
      ]
    : [
        { key: "display_name", label: "Entidade" },
        { key: "provider_id", label: "Provedor", type: "provider" },
        { key: "domainLabel", label: "Domínio" },
        { key: "environmentName", label: "Ambiente" },
        { key: "version", label: "Versão" },
        {
          key: "current_observation_state",
          label: "Estado atual",
          type: "status",
        },
      ];
  public constructor() {
    this.load();
  }
  public load(reset = true): void {
    if (this.busy()) return;
    try {
      if (reset) {
        const f = this.filters;
        this.activeQuery = {
          ...f,
          at: this.changesMode ? undefined : instant(f.at),
          from: this.changesMode ? instant(f.from) : undefined,
          to: this.changesMode ? instant(f.to) : undefined,
          limit: this.limit,
        };
        this.endpoint = this.changesMode
          ? "/changes"
          : f.domain
            ? "/domains/" + f.domain + "/entities"
            : "/entities";
        if (!this.changesMode && f.domain) delete this.activeQuery["domain"];
      }
    } catch (error) {
      this.error.set(errorMessage(error));
      return;
    }
    this.busy.set(true);
    this.error.set("");
    this.api
      .get<Page>(this.endpoint, {
        ...this.activeQuery,
        cursor: reset ? undefined : this.cursor(),
      })
      .pipe(finalize(() => this.busy.set(false)))
      .subscribe({
        next: (page) => {
          const rows = page.items.map((row) => ({
            ...row,
            display_name: entityName(row),
            entityLabel:
              row["external_id"] ?? text(row, "entity_id").slice(0, 8),
            domainLabel:
              DOMAIN_LABELS[text(row, "domain")] ?? text(row, "domain"),
            environmentName: this.catalog.environmentName(
              row["environment_id"],
            ),
          }));
          this.rows.set(reset ? rows : [...this.rows(), ...rows]);
          this.cursor.set(page.nextCursor ?? null);
        },
        error: (error) => this.error.set(errorMessage(error)),
      });
  }
  public open(row: Row): void {
    if (!this.changesMode) {
      void this.router.navigate(["/inventario", text(row, "id")]);
      return;
    }
    this.api
      .get<Row>("/changes/" + encodeURIComponent(text(row, "id")))
      .subscribe({
        next: (data) => this.selected.set(data),
        error: (error) => this.error.set(errorMessage(error)),
      });
  }
  public compare(reset = true): void {
    try {
      if (reset) {
        const from = instant(this.compareFrom);
        const to = instant(this.compareTo);
        if (!from || !to || from >= to)
          throw new Error("O instante inicial deve ser anterior ao final.");
        this.activeComparison = { from, to, limit: 100 };
        this.comparisonDomain = this.compareDomain;
      }
      this.comparing.set(true);
      this.compareError.set("");
      this.api
        .get<Page>("/domains/" + this.comparisonDomain + "/compare", {
          ...this.activeComparison,
          cursor: reset ? undefined : this.compareResult()?.nextCursor,
        })
        .pipe(finalize(() => this.comparing.set(false)))
        .subscribe({
          next: (page) =>
            this.compareResult.set(
              reset
                ? page
                : {
                    ...page,
                    items: [
                      ...(this.compareResult()?.items ?? []),
                      ...page.items,
                    ],
                  },
            ),
          error: (error) => this.compareError.set(errorMessage(error)),
        });
    } catch (error) {
      this.compareError.set(errorMessage(error));
    }
  }
}
