import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  signal,
} from "@angular/core";
import { DatePipe } from "@angular/common";
import { FormsModule } from "@angular/forms";
import { Router, RouterLink } from "@angular/router";
import { forkJoin, finalize } from "rxjs";
import { ApiService, errorMessage } from "../../core/api.service";
import { CatalogService } from "../../core/catalog.service";
import {
  DOMAINS,
  DOMAIN_LABELS,
  json,
  object,
  Page,
  Query,
  Row,
  text,
} from "../../core/models";
import { SessionService } from "../../core/session.service";
import {
  ButtonComponent,
  InputComponent,
  LoadingComponent,
  ModalComponent,
  NoticeComponent,
  StatusComponent,
  label,
} from "../../shared/ui";
import { IconComponent } from "../../shared/icon.component";
import { KubernetesCollectorSettingsComponent } from "./kubernetes-collector-settings.component";
import { ProviderComponent } from "../../shared/provider.component";
import {
  COLLECTION_COLUMNS,
  COLUMN_PREFERENCE_KEY,
  DEFAULT_COLLECTION_COLUMNS,
  restoreCollectionColumns,
} from "./collection-columns";
import {
  buildConfiguration,
  CollectionCapability,
  CollectionProvider,
  ConfigurationValues,
  splitConfiguration,
} from "./collection-config";

@Component({
  selector: "dl-collections",
  standalone: true,
  imports: [
    DatePipe,
    FormsModule,
    RouterLink,
    ButtonComponent,
    InputComponent,
    LoadingComponent,
    ModalComponent,
    NoticeComponent,
    StatusComponent,
    IconComponent,
    ProviderComponent,
    KubernetesCollectorSettingsComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page-heading">
      <div>
        <div class="breadcrumb">Operar / Sincronização</div>
        <h1>Coletas</h1>
        <p>Consulte o escopo, o agendamento e o resultado de cada coletor.</p>
      </div>
      <div class="button-group">
        <dl-button (pressed)="load()" [busy]="loading()"
          ><dl-icon name="sync" /> Atualizar</dl-button
        >
        @if (session.can("COLLECTION_WRITE")) {
          <dl-button
            appearance="primary"
            (pressed)="create()"
            [disabled]="metadataLoading() || !!metadataError()"
            ><dl-icon name="add" /> Nova coleta</dl-button
          >
        }
      </div>
    </div>
    <dl-notice
      [message]="metadataError()"
      [retryable]="true"
      (retry)="loadMetadata()"
    />
    <dl-notice [message]="error()" /><dl-notice
      kind="info"
      [message]="message()"
    />
    <form class="filter-panel collection-filters" (ngSubmit)="load()">
      <div class="filter-grid">
        <dl-input
          label="Pesquisar coletas"
          name="search"
          [(ngModel)]="filters.search"
          placeholder="Ambiente, provedor ou identificador"
        />
        <label class="field"
          >Provedor<select
            name="provider"
            [(ngModel)]="filters.provider"
            (ngModelChange)="filters.environment = ''"
          >
            <option value="">Todos os provedores</option>
            @for (provider of providers(); track provider.id) {
              <option [value]="provider.id">{{ provider.name }}</option>
            }
          </select></label
        >
        <label class="field"
          >Ambiente<select name="environment" [(ngModel)]="filters.environment">
            <option value="">Todos os autorizados</option>
            @for (env of filterEnvironments(); track env["id"]) {
              <option [value]="env['id']">{{ env["name"] }}</option>
            }
          </select></label
        >
        <label class="field"
          >Recurso<select name="filterDomain" [(ngModel)]="filters.domain">
            <option value="">Todos os recursos</option>
            @for (domain of domains; track domain) {
              <option [value]="domain">{{ domainLabels[domain] }}</option>
            }
          </select></label
        >
        <label class="field"
          >Agendamento<select name="enabled" [(ngModel)]="filters.enabled">
            <option value="">Todos</option>
            <option value="true">Automático habilitado</option>
            <option value="false">Somente sob demanda</option>
          </select></label
        >
        <label class="field"
          >Última execução<select
            name="lastStatus"
            [(ngModel)]="filters.lastStatus"
          >
            <option value="">Todos os resultados</option>
            <option value="NEVER_RUN">Nunca executada</option>
            @for (status of statuses; track status) {
              <option [value]="status">{{ statusLabel(status) }}</option>
            }
          </select></label
        >
      </div>
      <div class="filter-actions">
        <span>Filtros aplicados em todas as páginas da consulta.</span>
        <div class="button-group">
          <dl-button (pressed)="clearFilters()" [disabled]="loading()"
            >Limpar filtros</dl-button
          ><dl-button appearance="primary" type="submit" [busy]="loading()"
            >Pesquisar</dl-button
          >
        </div>
      </div>
    </form>
    <section class="panel collections-panel" [attr.aria-busy]="loading()">
      <div class="panel-heading">
        <div>
          <h2>Coletas configuradas</h2>
          <p>
            Uma definição por ambiente e recurso. Ordenação por identificador.
          </p>
        </div>
        <div class="collection-list-tools">
          <dl-button (pressed)="columnPicker.set(true)"
            ><dl-icon name="grid" /> Colunas</dl-button
          ><label class="page-size"
            >Por página<select
              name="pageSize"
              [ngModel]="pageSize"
              (ngModelChange)="changePageSize($event)"
              [disabled]="loading()"
            >
              @for (size of pageSizes; track size) {
                <option [ngValue]="size">{{ size }}</option>
              }
            </select></label
          >
        </div>
      </div>
      @if (loading() && !rows().length) {
        <dl-loading />
      } @else {
        <div
          class="table-scroll collections-scroll"
          tabindex="0"
          role="region"
          aria-label="Tabela de coletas; role horizontalmente para ver as colunas selecionadas"
        >
          <table class="collections-table" [style.min-width.px]="tableWidth()">
            <caption class="sr-only">
              Coletas configuradas. Uma informação por coluna.
            </caption>
            <colgroup>
              @for (column of visibleColumns(); track column.key) {
                <col [style.width.px]="column.width" />
              }
            </colgroup>
            <thead>
              <tr>
                @for (column of visibleColumns(); track column.key) {
                  <th
                    scope="col"
                    [class.numeric-cell]="column.type === 'number'"
                  >
                    {{ column.label }}
                  </th>
                }
              </tr>
            </thead>
            <tbody>
              @for (row of rows(); track row["id"]) {
                <tr>
                  @for (column of visibleColumns(); track column.key) {
                    <td
                      [class.numeric-cell]="column.type === 'number'"
                      [class.collection-actions-cell]="
                        column.type === 'actions'
                      "
                    >
                      @if (column.key === "domain") {
                        <button
                          class="text-button cell-main"
                          (click)="open(row)"
                        >
                          {{
                            domainLabels[value(row, "domain")] ||
                              value(row, "domain")
                          }}
                        </button>
                      } @else if (column.type === "provider") {
                        <dl-provider [value]="row[column.key]" />
                      } @else if (column.key === "enabled") {
                        <span
                          class="schedule-label"
                          [class.scheduled]="row['enabled']"
                          >{{
                            row["enabled"] ? "Automático" : "Sob demanda"
                          }}</span
                        >
                      } @else if (column.type === "status") {
                        @if (row[column.key]) {
                          <dl-status [value]="row[column.key]" />
                        } @else {
                          <span class="muted">{{
                            column.key === "last_status"
                              ? "Nunca executada"
                              : "—"
                          }}</span>
                        }
                      } @else if (column.type === "date") {
                        @if (cellValue(row, column.key)) {
                          <time
                            class="collection-date"
                            [attr.datetime]="cellValue(row, column.key)"
                            >{{
                              date(cellValue(row, column.key))
                                | date: "dd/MM/yyyy HH:mm"
                            }}</time
                          >
                        } @else {
                          <span class="muted">—</span>
                        }
                      } @else if (column.type === "boolean") {
                        <span>{{
                          cellValue(row, column.key) == null
                            ? "—"
                            : cellValue(row, column.key)
                              ? "Sim"
                              : "Não"
                        }}</span>
                      } @else if (column.type === "interval") {
                        {{ intervalLabel(row[column.key]) }}
                      } @else if (column.type === "actions") {
                        <div class="collection-row-actions">
                          <dl-button
                            appearance="subtle"
                            (pressed)="open(row)"
                            [disabled]="opening()"
                            >Detalhes</dl-button
                          >
                          @if (session.can("COLLECTION_WRITE")) {
                            <dl-button
                              (pressed)="requestSync(row)"
                              [disabled]="!canRun(row)"
                              >Executar</dl-button
                            >
                          }
                        </div>
                      } @else {
                        <span
                          [class.collection-error-code]="
                            column.key === 'last_error_code'
                          "
                          [class.collection-full-id]="column.key === 'id'"
                          >{{ cellValue(row, column.key) ?? "—" }}</span
                        >
                      }
                    </td>
                  }
                </tr>
              } @empty {
                <tr>
                  <td
                    [attr.colspan]="visibleColumns().length"
                    class="empty-cell"
                  >
                    <strong>{{
                      hasAppliedFilters
                        ? "Nenhuma coleta corresponde à pesquisa"
                        : "Nenhuma coleta configurada"
                    }}</strong>
                    <p>
                      {{
                        hasAppliedFilters
                          ? "Ajuste os filtros ou limpe a pesquisa."
                          : "Cadastre uma coleta escolhendo o provedor, ambiente e recurso."
                      }}
                    </p>
                  </td>
                </tr>
              }
            </tbody>
          </table>
        </div>
      }
      <div class="collection-pagination">
        <span role="status" aria-live="polite"
          >Página {{ pageIndex() + 1 }}
          @if (rows().length) {
            · {{ pageIndex() * pageSize + 1 }}–{{
              pageIndex() * pageSize + rows().length
            }}
            registros
          } @else {
            · 0 registros
          }
          @if (cursor()) {
            · há mais resultados
          }
        </span>
        <div class="button-group">
          <dl-button
            (pressed)="previousPage()"
            [disabled]="loading() || pageIndex() === 0"
            >Anterior</dl-button
          ><dl-button (pressed)="nextPage()" [disabled]="loading() || !cursor()"
            >Próxima</dl-button
          >
        </div>
      </div>
    </section>
    @if (columnPicker()) {
      <dl-modal title="Colunas da tabela" (closed)="columnPicker.set(false)"
        ><p class="muted">
          Escolha as informações que deseja exibir. A seleção fica salva neste
          navegador.
        </p>
        <fieldset class="column-options">
          <legend class="sr-only">Informações visíveis</legend>
          @for (column of allColumns; track column.key) {
            <label class="checkbox-field"
              ><input
                type="checkbox"
                [checked]="visibleKeys().includes(column.key)"
                [disabled]="
                  column.key === 'actions' ||
                  (visibleKeys().length <= 2 &&
                    visibleKeys().includes(column.key))
                "
                (change)="toggleColumn(column.key, $event)"
              />{{ column.label }}</label
            >
          }
        </fieldset>
        <div class="collection-editor-footer">
          <dl-button (pressed)="resetColumns()">Restaurar padrão</dl-button
          ><dl-button appearance="primary" (pressed)="columnPicker.set(false)"
            >Concluir</dl-button
          >
        </div></dl-modal
      >
    }
    @if (editor()) {
      <dl-modal
        [wide]="true"
        [title]="
          editingId ? 'Detalhes e configuração da coleta' : 'Nova coleta'
        "
        (closed)="closeEditor()"
      >
        <form
          class="form-stack collection-editor"
          #collectionForm="ngForm"
          (ngSubmit)="save()"
        >
          @if (selected(); as row) {
            <div class="collection-detail-summary">
              <div>
                <span>Identificador</span><code>{{ row["id"] }}</code>
              </div>
              <div>
                <span>Último resultado</span>
                @if (row["domain"] === "KUBERNETES" && row["last_execution_id"]) {
              <a routerLink="/kubernetes" [queryParams]="{analysis: row['last_execution_id']}">Abrir resultado Kubernetes</a>
            }
            @if (row["last_execution_id"]) {
                  <dl-status [value]="row['last_status']" />
                } @else {
                  <strong>Nunca executada</strong>
                }
              </div>
              <div>
                <span>Processados / páginas</span
                ><strong
                  >{{ row["last_processed"] ?? "—" }} /
                  {{ row["last_pages"] ?? "—" }}</strong
                >
              </div>
            </div>
            @if (row["in_flight"]) {
              <dl-notice
                kind="info"
                message="Esta coleta está em andamento. A edição será liberada após a conclusão."
              />
            }
            @if (row["domain"] === "KUBERNETES" && row["last_execution_id"]) {
              <a routerLink="/kubernetes" [queryParams]="{analysis: row['last_execution_id']}">Abrir resultado Kubernetes</a>
            }
            @if (row["last_execution_id"]) {
              <a
                [routerLink]="['/execucoes']"
                [queryParams]="{ id: row['last_execution_id'] }"
                >Abrir última execução</a
              >
            }
          }
          <fieldset
            class="collection-provider-picker"
            [disabled]="
              !!editingId || saving() || !session.can('COLLECTION_WRITE')
            "
          >
            <legend>1. Provedor</legend>
            <div class="collection-provider-options">
              @for (provider of providers(); track provider.id) {
                <button
                  type="button"
                  [class.selected]="providerId === provider.id"
                  [attr.aria-pressed]="providerId === provider.id"
                  (click)="selectProvider(provider.id)"
                >
                  <dl-provider [value]="provider.id" /><span>{{
                    provider.collectionCapabilities.length
                      ? provider.collectionCapabilities.length +
                        " recursos disponíveis"
                      : "Sem coletor disponível"
                  }}</span>
                </button>
              }
            </div>
          </fieldset>
          @if (!capabilities().length) {
            <dl-notice
              kind="info"
              message="Este provedor ainda não possui coletores instalados. Escolha um provedor disponível para configurar a coleta."
            />
          }
          <fieldset
            class="collection-configuration"
            [disabled]="
              saving() ||
              !session.can('COLLECTION_WRITE') ||
              !!selected()?.['in_flight'] ||
              !capabilities().length
            "
          >
            <legend>2. Ambiente e recurso</legend>
            <div class="form-grid">
              <label class="field"
                >{{ form.domain === "KUBERNETES" ? "Configuração de ambiente" : "Ambiente" }}<select
                  name="environment"
                  [(ngModel)]="form.environmentId"
                  (ngModelChange)="clearKubernetesScope()"
                  [disabled]="!!editingId"
                  required
                >
                  <option value="">{{ form.domain === "KUBERNETES" ? "Selecione uma configuração de ambiente" : "Selecione um ambiente" }}</option>
                  @for (env of availableEnvironments(); track env["id"]) {
                    <option
                      [value]="env['id']"
                      [disabled]="env['enabled'] === false && !editingId"
                    >
                      {{ env["name"] }}
                    </option>
                  }
                </select>
                @if (!availableEnvironments().length && capabilities().length) {
                  <small
                    >Nenhum ambiente autorizado para este provedor.
                    <a routerLink="/catalogo">Gerenciar configurações de ambientes</a></small
                  >
                }
              </label>
              <label class="field"
                >Recurso a coletar<select
                  name="domain"
                  [ngModel]="form.domain"
                  (ngModelChange)="selectDomain($event)"
                  [disabled]="!!editingId"
                  required
                >
                  <option value="">Selecione um recurso</option>
                  @for (capability of capabilities(); track capability.domain) {
                    <option [value]="capability.domain">
                      {{ domainLabels[capability.domain] || capability.domain }}
                    </option>
                  }
                </select></label
              >
            </div>
            @if (editingId) {
              <p class="muted small">
                O provedor, o ambiente e o recurso identificam a coleta e são
                permanentes.
              </p>
            }
          </fieldset>
          @if (capability(); as capability) {
            <fieldset class="collection-configuration" [disabled]="!canEdit()">
              <legend>
                3. Parâmetros de
                {{ domainLabels[capability.domain] || capability.domain }}
              </legend>
              @if (form.domain === "KUBERNETES") {
                <dl-kubernetes-collector-settings [environmentId]="form.environmentId" [values]="fieldValues"
                  (valuesChange)="fieldValues = $event" [disabled]="!canEdit()" (busyChange)="kubernetesBusy.set($event)" (readyChange)="kubernetesReady.set($event)" />
              } @else {
              @for (field of capability.configurationFields; track field.key) {
                @if (field.type === "boolean") {
                  <label class="checkbox-field"
                    ><input
                      type="checkbox"
                      [name]="'param-' + field.key"
                      [(ngModel)]="fieldValues[field.key]"
                    />{{ field.label }}</label
                  >
                  <p class="field-hint">{{ field.description }}</p>
                } @else if (field.type === "string-list") {
                  <label class="field"
                    >{{ field.label
                    }}<textarea
                      [name]="'param-' + field.key"
                      [(ngModel)]="fieldValues[field.key]"
                      [required]="field.required"
                      rows="4"
                      spellcheck="false"
                      placeholder="builtin:..."
                    ></textarea
                    ><small>{{ field.description }}</small></label
                  >
                } @else {
                  <dl-input
                    [label]="field.label"
                    [name]="'param-' + field.key"
                    [(ngModel)]="fieldValues[field.key]"
                    [required]="field.required"
                    [hint]="field.description"
                    [disabled]="!canEdit()"
                  />
                }
              } @empty {
                <p class="muted small">
                  Este recurso utiliza o escopo padrão do coletor e não exige
                  parâmetros específicos.
                </p>
              }
              <details class="advanced-collection-config">
                <summary>Parâmetros avançados (JSON)</summary>
                <p class="muted small">
                  Campos adicionais são preservados na edição. Não informe
                  credenciais; elas pertencem ao ambiente.
                </p>
                <label class="field"
                  >Configuração adicional<textarea
                    name="config"
                    [(ngModel)]="form.config"
                    rows="5"
                    spellcheck="false"
                    required
                  ></textarea>
                </label>
              </details>
              }
            </fieldset>
            <fieldset class="collection-configuration" [disabled]="!canEdit()">
              <legend>4. Execução e agendamento</legend>
              <label class="checkbox-field"
                ><input
                  type="checkbox"
                  name="enabled"
                  [(ngModel)]="form.enabled"
                />Habilitar agendamento automático</label
              >
              <p class="field-hint">
                {{
                  form.enabled
                    ? "O serviço enfileira a coleta periodicamente."
                    : "A coleta será executada somente quando solicitada."
                }}
              </p>
              @if (form.enabled) {
                <label class="field collection-interval"
                  >Intervalo em segundos<input
                    type="number"
                    name="interval"
                    [(ngModel)]="form.intervalSeconds"
                    [min]="capability.minIntervalSeconds"
                    [max]="capability.maxIntervalSeconds"
                    required
                  /><small
                    >Entre {{ capability.minIntervalSeconds }} e
                    {{ capability.maxIntervalSeconds }} segundos · a cada
                    {{ intervalLabel(form.intervalSeconds) }}</small
                  ></label
                >
              }
            </fieldset>
          }
          <dl-notice [message]="formError()" />
          <div class="collection-editor-footer">
            <span class="muted small"
              >Somente os recursos informados pelo serviço estão
              disponíveis.</span
            >
            <div class="button-group">
              <dl-button (pressed)="closeEditor()" [disabled]="saving()"
                >Fechar</dl-button
              >
              @if (session.can("COLLECTION_WRITE")) {
                <dl-button
                  appearance="primary"
                  type="submit"
                  [disabled]="
                    collectionForm.invalid ||
                    !canEdit() ||
                    (form.domain === 'KUBERNETES' && (kubernetesBusy() || !kubernetesReady() || !fieldValues['clusterUid'])) ||
                    !form.environmentId ||
                    !form.domain
                  "
                  [busy]="saving()"
                  >{{
                    editingId ? "Salvar alterações" : "Criar coleta"
                  }}</dl-button
                >
              }
            </div>
          </div>
        </form>
      </dl-modal>
    }
    @if (syncId()) {
      <dl-modal title="Executar coleta sob demanda" (closed)="syncId.set('')"
        ><form class="form-stack" (ngSubmit)="sync()">
          <dl-provider [value]="syncProvider" />
          <p>{{ syncDescription }}</p>
          <label class="field"
            >Modo de execução<select name="syncMode" [(ngModel)]="syncMode">
              @for (mode of syncModes; track mode) {
                <option [value]="mode">{{ statusLabel(mode) }}</option>
              }
            </select></label
          >
          <p class="muted small">
            A solicitação entra na fila e pode consultar APIs do provedor. O
            agendamento existente é preservado.
          </p>
          <dl-notice [message]="formError()" /><dl-button
            appearance="primary"
            type="submit"
            [busy]="saving()"
            [disabled]="saving() || !syncModes.includes(syncMode)"
            >Confirmar execução</dl-button
          >
        </form></dl-modal
      >
    }
  `,
})
export class CollectionsComponent {
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  public readonly catalog = inject(CatalogService);
  public readonly session = inject(SessionService);
  public readonly domains = DOMAINS;
  public readonly domainLabels = DOMAIN_LABELS;
  public readonly statusLabel = label;
  public readonly statuses = [
    "QUEUED",
    "RUNNING",
    "COMPLETED",
    "PARTIALLY_COMPLETED",
    "FAILED",
    "CANCELLED",
  ];
  public readonly allColumns = COLLECTION_COLUMNS;
  public readonly columnPicker = signal(false);
  public readonly visibleKeys = signal(restoreCollectionColumns());
  public readonly visibleColumns = computed(() =>
    COLLECTION_COLUMNS.filter((column) =>
      this.visibleKeys().includes(column.key),
    ),
  );
  public readonly tableWidth = computed(() =>
    this.visibleColumns().reduce((sum, column) => sum + column.width, 0),
  );
  public readonly pageSizes = [10, 25, 50, 100];
  public readonly providers = signal<CollectionProvider[]>([]);
  public readonly metadataLoading = signal(false);
  public readonly metadataError = signal("");
  public readonly rows = signal<Row[]>([]);
  public readonly cursor = signal<string | null>(null);
  public readonly pageIndex = signal(0);
  public readonly loading = signal(false);
  public readonly opening = signal(false);
  public readonly saving = signal(false);
  public readonly kubernetesBusy = signal(false);
  public readonly kubernetesReady = signal(false);
  public readonly editor = signal(false);
  public readonly selected = signal<Row | null>(null);
  public readonly syncId = signal("");
  public readonly error = signal("");
  public readonly formError = signal("");
  public readonly message = signal("");
  public filters = {
    search: "",
    provider: "",
    environment: "",
    domain: "",
    enabled: "",
    lastStatus: "",
  };
  public pageSize = 25;
  public hasAppliedFilters = false;
  public editingId = "";
  public providerId = "";
  public fieldValues: ConfigurationValues = {};
  public syncMode = "FULL_SYNC";
  public syncProvider = "";
  public syncDescription = "";
  public syncModes: string[] = [];
  public form = {
    environmentId: "",
    domain: "",
    intervalSeconds: 720,
    enabled: true,
    config: "{}",
  };
  private activeQuery: Query = {};
  private originalConfig: Row | undefined;
  private pageCursors: (string | null)[] = [null];
  public constructor() {
    this.loadMetadata();
    this.load();
  }
  public value(row: Row, key: string): string {
    return text(row, key);
  }
  public date(value: unknown): string | null {
    return value ? String(value) : null;
  }
  public loadMetadata(): void {
    this.metadataLoading.set(true);
    this.metadataError.set("");
    forkJoin({
      providers: this.api.get<CollectionProvider[]>("/providers"),
      environments: this.api.get<Row[]>("/environments"),
    })
      .pipe(finalize(() => this.metadataLoading.set(false)))
      .subscribe({
        next: (data) => {
          this.providers.set(
            data.providers.map((provider) => ({
              ...provider,
              collectionCapabilities: provider.collectionCapabilities ?? [],
            })),
          );
          this.catalog.environments.set(data.environments);
        },
        error: (error) =>
          this.metadataError.set(
            "Não foi possível carregar os recursos de coleta. " +
              errorMessage(error),
          ),
      });
  }
  public load(reset = true): void {
    if (this.loading()) return;
    let query = this.activeQuery;
    if (reset) {
      if (this.filters.search.trim().length > 120) {
        this.error.set("Use até 120 caracteres na pesquisa.");
        return;
      }
      query = {
        ...this.filters,
        search: this.filters.search.trim(),
        limit: this.pageSize,
      };
    }
    this.fetchPage(
      reset ? 0 : this.pageIndex(),
      reset ? null : this.pageCursors[this.pageIndex()],
      reset,
      query,
    );
  }
  private fetchPage(
    index: number,
    cursor: string | null,
    reset = false,
    query: Query = this.activeQuery,
  ): void {
    if (this.loading()) return;
    this.loading.set(true);
    this.error.set("");
    this.api
      .get<Page>("/collections", { ...query, cursor })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (page) => {
          this.activeQuery = { ...query };
          this.hasAppliedFilters = Object.entries(query).some(
            ([key, value]) => key !== "limit" && value !== "" && value != null,
          );
          this.rows.set(page.items);
          this.cursor.set(page.nextCursor ?? null);
          this.pageIndex.set(index);
          if (reset) this.pageCursors = [null];
          this.pageCursors[index] = cursor;
        },
        error: (error) => {
          if (reset) this.pageSize = Number(this.activeQuery["limit"] ?? 25);
          this.error.set(errorMessage(error));
        },
      });
  }
  public nextPage(): void {
    if (!this.cursor() || this.loading()) return;
    this.fetchPage(this.pageIndex() + 1, this.cursor());
  }
  public previousPage(): void {
    if (this.pageIndex() <= 0 || this.loading()) return;
    const index = this.pageIndex() - 1;
    this.fetchPage(index, this.pageCursors[index]);
  }
  public changePageSize(size: number): void {
    if (!this.pageSizes.includes(size)) return;
    this.pageSize = size;
    this.load();
  }
  public clearFilters(): void {
    this.filters = {
      search: "",
      provider: "",
      environment: "",
      domain: "",
      enabled: "",
      lastStatus: "",
    };
    this.load();
  }
  public filterEnvironments(): Row[] {
    return this.catalog
      .environments()
      .filter(
        (env) =>
          !this.filters.provider ||
          env["provider_id"] === this.filters.provider,
      );
  }
  public availableEnvironments(): Row[] {
    return this.catalog
      .environments()
      .filter((env) => env["provider_id"] === this.providerId);
  }
  public capabilities(): CollectionCapability[] {
    return (
      this.providers().find((provider) => provider.id === this.providerId)
        ?.collectionCapabilities ?? []
    );
  }
  public capability(): CollectionCapability | undefined {
    return this.capabilities().find(
      (capability) => capability.domain === this.form.domain,
    );
  }
  public canEdit(): boolean {
    return (
      this.session.can("COLLECTION_WRITE") &&
      !this.saving() &&
      !this.metadataLoading() &&
      !this.metadataError() &&
      !!this.capability() &&
      !this.selected()?.["in_flight"]
    );
  }
  public canRun(row: Row): boolean {
    const provider = this.providers().find(
      (provider) => provider.id === row["provider_id"],
    );
    return (
      this.session.can("COLLECTION_WRITE") &&
      !this.loading() &&
      !row["in_flight"] &&
      row["environment_enabled"] !== false &&
      !!provider?.collectionCapabilities.some(
        (capability) => capability.domain === row["domain"],
      )
    );
  }
  public create(): void {
    this.editingId = "";
    this.selected.set(null);
    this.form = {
      environmentId: "",
      domain: "",
      intervalSeconds: 720,
      enabled: true,
      config: "{}",
    };
    this.selectProvider(
      this.providers().find(
        (provider) => provider.collectionCapabilities.length,
      )?.id ??
        this.providers()[0]?.id ??
        "",
    );
    this.formError.set("");
    this.editor.set(true);
  }
  public selectProvider(provider: string): void {
    if (this.editingId) return;
    this.providerId = provider;
    this.form.environmentId = "";
    this.form.domain =
      this.capabilities().find((capability) => capability.domain === "HOST")
        ?.domain ??
      this.capabilities()[0]?.domain ??
      "";
    this.configureFields({});
  }
  public clearKubernetesScope(): void {
    this.kubernetesReady.set(false);
    if (this.form.domain === "KUBERNETES" && !this.editingId) {
      this.fieldValues = { ...this.fieldValues, clusterUid: "", namespaces: "" };
    }
  }
  public selectDomain(domain: string): void {
    if (this.editingId) return;
    this.form.domain = domain;
    if (domain === "KUBERNETES" && !this.availableEnvironments().some(env => env['id'] === this.form.environmentId))
      this.form.environmentId = "";
    this.configureFields({});
  }
  private configureFields(config: Row): void {
    this.kubernetesBusy.set(false);
    this.originalConfig = this.editingId ? config : undefined;
    const split = splitConfiguration(this.capability(), config);
    this.fieldValues = split.values;
    this.form.config = json(split.advanced);
  }
  public closeEditor(): void {
    if (!this.saving()) this.editor.set(false);
  }
  public open(row: Row): void {
    if (this.opening()) return;
    this.opening.set(true);
    this.error.set("");
    this.api
      .get<Row>("/collections/" + encodeURIComponent(text(row, "id")))
      .pipe(finalize(() => this.opening.set(false)))
      .subscribe({
        next: (data) => {
          this.editingId = text(data, "id");
          this.providerId =
            text(row, "provider_id") ||
            text(
              this.catalog
                .environments()
                .find((env) => env["id"] === data["environment_id"]),
              "provider_id",
            );
          this.selected.set({ ...row, ...data });
          this.form = {
            environmentId: text(data, "environment_id"),
            domain: text(data, "domain"),
            intervalSeconds: Number(data["interval_seconds"]),
            enabled: !!data["enabled"],
            config: "{}",
          };
          this.configureFields(object(data["config"]));
          this.formError.set("");
          this.editor.set(true);
        },
        error: (error) => this.error.set(errorMessage(error)),
      });
  }
  public save(): void {
    if (!this.canEdit() || (this.form.domain === "KUBERNETES" && (this.kubernetesBusy() || !this.kubernetesReady() || !this.fieldValues['clusterUid']))) return;
    try {
      const capability = this.capability()!;
      const environment = this.availableEnvironments().find(
        (env) => env["id"] === this.form.environmentId,
      );
      if (!environment)
        throw new Error("Selecione um ambiente autorizado para este provedor.");
      if (
        !Number.isInteger(this.form.intervalSeconds) ||
        this.form.intervalSeconds < capability.minIntervalSeconds ||
        this.form.intervalSeconds > capability.maxIntervalSeconds
      )
        throw new Error("Informe um intervalo válido para o coletor.");
      const body = {
        ...this.form,
        config: buildConfiguration(
          capability,
          this.fieldValues,
          this.form.config,
          this.originalConfig,
        ),
      };
      this.saving.set(true);
      this.formError.set("");
      const request = this.editingId
        ? this.api.put(
            "/collections/" + encodeURIComponent(this.editingId),
            body,
          )
        : this.api.post("/collections", body);
      request.pipe(finalize(() => this.saving.set(false))).subscribe({
        next: () => {
          this.editor.set(false);
          this.message.set("Coleta salva com sucesso.");
          this.load();
        },
        error: (error) => this.formError.set(errorMessage(error)),
      });
    } catch (error) {
      this.formError.set(errorMessage(error));
    }
  }
  public requestSync(row: Row): void {
    if (!this.canRun(row)) return;
    const provider = this.providers().find(
      (provider) => provider.id === row["provider_id"],
    )!;
    this.syncModes =
      provider.collectionCapabilities.find(
        (capability) => capability.domain === row["domain"],
      )?.syncModes ?? [];
    this.syncProvider = provider.id;
    this.syncDescription =
      (DOMAIN_LABELS[text(row, "domain")] ?? text(row, "domain")) +
      " · " +
      text(row, "environment_name");
    this.syncMode = this.syncModes[0] ?? "";
    this.formError.set("");
    this.syncId.set(text(row, "id"));
  }
  public sync(): void {
    if (
      !this.session.can("COLLECTION_WRITE") ||
      this.saving() ||
      !this.syncModes.includes(this.syncMode)
    )
      return;
    this.saving.set(true);
    this.formError.set("");
    this.api
      .post<{ executionId: string }>(
        "/collections/" + encodeURIComponent(this.syncId()) + "/sync",
        { mode: this.syncMode },
      )
      .pipe(finalize(() => this.saving.set(false)))
      .subscribe({
        next: (data) => {
          this.syncId.set("");
          void this.router.navigate(["/execucoes"], {
            queryParams: { id: data.executionId },
          });
        },
        error: (error) => this.formError.set(errorMessage(error)),
      });
  }
  public toggleColumn(key: string, event: Event): void {
    if (key === "actions") return;
    const checked = (event.target as HTMLInputElement).checked;
    if (!checked && this.visibleKeys().length <= 2) return;
    this.visibleKeys.update((keys) =>
      checked
        ? [...new Set([...keys, key])]
        : keys.filter((value) => value !== key),
    );
    this.persistColumns();
  }
  public resetColumns(): void {
    this.visibleKeys.set([...DEFAULT_COLLECTION_COLUMNS]);
    this.persistColumns();
  }
  private persistColumns(): void {
    try {
      localStorage.setItem(
        COLUMN_PREFERENCE_KEY,
        JSON.stringify(this.visibleKeys()),
      );
    } catch {
      /* Preferences still work for this page. */
    }
  }
  public cellValue(row: Row, key: string): unknown {
    if (key === "next_run_at")
      return row["enabled"] && row["environment_enabled"] !== false
        ? row[key]
        : null;
    const config = object(row["config"]);
    if (key === "discoveryFrom") return config["from"];
    if (key === "schemaCount")
      return Array.isArray(config["schemas"]) ? config["schemas"].length : null;
    if (key === "ownershipEnabled") return config["ownershipEnabled"];
    return row[key];
  }
  public intervalLabel(value: unknown): string {
    const seconds = Number(value);
    if (!Number.isFinite(seconds) || seconds <= 0) return "—";
    if (seconds < 60) return seconds + " s";
    if (seconds % 3600 === 0) return seconds / 3600 + " h";
    if (seconds % 60 === 0) return seconds / 60 + " min";
    return seconds + " s";
  }
  public scopeSummary(row: Row): string {
    const config = object(row["config"]);
    if (row["domain"] === "KUBERNETES") {
      if (!config["clusterUid"]) return "Configure o cluster e a janela móvel";
      return String(config["clusterUid"]) + " · últimos " + this.intervalLabel(config["lookbackSeconds"] ?? 1800) +
        (Array.isArray(config["namespaces"]) && config["namespaces"].length ? " · " + config["namespaces"].length + " namespaces" : " · todos os namespaces");
    }
    if (Array.isArray(config["schemas"]))
      return config["schemas"].length + " schemas selecionados";
    return [
      config["from"] ? "Janela: " + String(config["from"]) : "Escopo padrão",
      config["ownershipEnabled"] === true ? "com responsabilidade" : "",
    ]
      .filter(Boolean)
      .join(" · ");
  }
}
