import {
  ChangeDetectionStrategy,
  Component,
  inject,
  signal,
} from "@angular/core";
import { Router, RouterLink } from "@angular/router";
import { forkJoin, finalize } from "rxjs";
import { ApiService, errorMessage } from "../../core/api.service";
import { Page, Row, text } from "../../core/models";
import { SessionService } from "../../core/session.service";
import {
  ButtonComponent,
  Column,
  LoadingComponent,
  NoticeComponent,
  TableComponent,
} from "../../shared/ui";
import { IconComponent } from "../../shared/icon.component";

@Component({
  selector: "dl-dashboard",
  standalone: true,
  imports: [
    RouterLink,
    ButtonComponent,
    IconComponent,
    TableComponent,
    LoadingComponent,
    NoticeComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: ` <div class="page-heading">
      <div>
        <div class="breadcrumb">Workspace / Visão geral</div>
        <h1>Visão geral</h1>
        <p>Um ponto de partida para entender seus ambientes.</p>
      </div>
      <dl-button (pressed)="load()" [busy]="loading()"
        ><dl-icon name="sync" /> Atualizar</dl-button
      >
    </div>
    <dl-notice [message]="error()" [retryable]="true" (retry)="load()" />
    <section class="welcome-banner">
      <div>
        <span class="eyebrow">CONTEXTO PARA DECIDIR</span>
        <h2>Acompanhe o que mudou.<br />Preserve o que você sabe.</h2>
        <p>
          Inventário, configurações e alterações conectados por um histórico
          confiável.
        </p>
        <a class="primary-link" routerLink="/inventario">Explorar inventário</a>
      </div>
      <div class="banner-art" aria-hidden="true">
        <div class="art-ring ring-one"></div>
        <div class="art-ring ring-two"></div>
        <div class="art-center"><dl-icon name="database" /></div>
        <span class="art-point p1"></span><span class="art-point p2"></span
        ><span class="art-point p3"></span>
      </div>
    </section>
    @if (loading()) {
      <dl-loading />
    } @else {
      <section class="metric-grid" aria-label="Resumo da consulta">
        <article class="metric-card">
          <span class="metric-icon blue"><dl-icon name="globe" /></span
          ><span>Ambientes acessíveis</span
          ><strong>{{ environments().length }}</strong
          ><small>Concedidos à sua identidade</small>
        </article>
        <article class="metric-card">
          <span class="metric-icon purple"><dl-icon name="sync" /></span
          ><span>Coletas configuradas</span
          ><strong
            >{{ collections().items.length
            }}{{ collections().nextCursor ? "+" : "" }}</strong
          ><small>{{ enabledCollections() }} habilitadas nesta página</small>
        </article>
        <article class="metric-card">
          <span class="metric-icon teal"><dl-icon name="clock" /></span
          ><span>Execuções consultadas</span
          ><strong
            >{{ executions().items.length
            }}{{ executions().nextCursor ? "+" : "" }}</strong
          ><small>Até 100 registros por consulta</small>
        </article>
        <article class="metric-card">
          <span class="metric-icon amber"><dl-icon name="branch" /></span
          ><span>Alterações consultadas</span
          ><strong
            >{{ changes().items.length
            }}{{ changes().nextCursor ? "+" : "" }}</strong
          ><small>Histórico preservado por entidade</small>
        </article>
      </section>
    }
    <div class="dashboard-columns">
      <section class="panel">
        <div class="panel-heading">
          <div>
            <h2>Execuções em foco</h2>
            <p>Resultados da consulta atual, ordenados por identificador.</p>
          </div>
          <a routerLink="/execucoes">Ver execuções</a>
        </div>
        <dl-table
          [rows]="executions().items.slice(0, 6)"
          [columns]="executionColumns"
          [interactive]="true"
          (selected)="openExecution($event)"
          caption="Execuções consultadas"
          emptyTitle="Ainda não há execuções"
          emptyMessage="Crie uma coleta e solicite a primeira sincronização."
        />
      </section>
      <section class="panel getting-started">
        <h2>Seu próximo passo</h2>
        <p>Transforme os dados coletados em contexto para sua operação.</p>
        <a routerLink="/catalogo"
          ><span class="step-icon"><dl-icon name="globe" /></span>
          <div>
            <strong>Conecte um ambiente</strong
            ><span>Confira os provedores e ambientes autorizados.</span>
          </div></a
        ><a routerLink="/coletas"
          ><span class="step-icon"><dl-icon name="sync" /></span>
          <div>
            <strong>Organize suas coletas</strong
            ><span>Defina o domínio e o intervalo de sincronização.</span>
          </div></a
        ><a routerLink="/alteracoes"
          ><span class="step-icon"><dl-icon name="branch" /></span>
          <div>
            <strong>Entenda as mudanças</strong
            ><span>Explore versões, diferenças e avaliações.</span>
          </div></a
        >
      </section>
    </div>`,
})
export class DashboardComponent {
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  public readonly session = inject(SessionService);
  public readonly loading = signal(false);
  public readonly error = signal("");
  public readonly environments = signal<Row[]>([]);
  public readonly collections = signal<Page>({ items: [] });
  public readonly executions = signal<Page>({ items: [] });
  public readonly changes = signal<Page>({ items: [] });
  public readonly executionColumns: Column[] = [
    { key: "domain", label: "Domínio / coleta" },
    { key: "mode", label: "Modo", type: "status" },
    { key: "status", label: "Situação", type: "status" },
    { key: "requested_at", label: "Solicitada", type: "date" },
  ];
  public constructor() {
    this.load();
  }
  public load(): void {
    this.loading.set(true);
    this.error.set("");
    forkJoin({
      environments: this.api.get<Row[]>("/environments"),
      collections: this.api.get<Page>("/collections", { limit: 100 }),
      executions: this.api.get<Page>("/collections/executions", { limit: 100 }),
      changes: this.api.get<Page>("/changes", { limit: 100 }),
    })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (data) => {
          this.environments.set(data.environments);
          this.collections.set(data.collections);
          this.executions.set({
            ...data.executions,
            items: data.executions.items.map((r) => ({
              ...r,
              domain: text(r, "collection_id").slice(0, 8),
            })),
          });
          this.changes.set(data.changes);
        },
        error: (error) => this.error.set(errorMessage(error)),
      });
  }
  public enabledCollections(): number {
    return this.collections().items.filter((r) => !!r["enabled"]).length;
  }
  public openExecution(row: Row): void {
    void this.router.navigate(["/execucoes"], {
      queryParams: { id: text(row, "id") },
    });
  }
}
