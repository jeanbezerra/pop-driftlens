import {
  ChangeDetectionStrategy,
  Component,
  inject,
  signal,
} from "@angular/core";
import { FormsModule } from "@angular/forms";
import { ActivatedRoute, RouterLink } from "@angular/router";
import { forkJoin, finalize } from "rxjs";
import { ApiService, errorMessage } from "../../core/api.service";
import { CatalogService } from "../../core/catalog.service";
import { DOMAIN_LABELS, Row } from "../../core/models";
import { SessionService } from "../../core/session.service";
import {
  ButtonComponent,
  Column,
  InputComponent,
  ModalComponent,
  NoticeComponent,
  TableComponent,
} from "../../shared/ui";
import { ProviderComponent } from "../../shared/provider.component";
import { CredentialPickerComponent } from "../../shared/credential-picker.component";
import { KubernetesConnectionComponent } from "./kubernetes-connection.component";
import { IconComponent } from "../../shared/icon.component";

@Component({
  selector: "dl-catalog",
  standalone: true,
  imports: [
    FormsModule,
    RouterLink,
    ButtonComponent,
    InputComponent,
    ModalComponent,
    NoticeComponent,
    TableComponent,
    IconComponent,
    ProviderComponent,
    CredentialPickerComponent,
    KubernetesConnectionComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: ` <div class="page-heading">
      <div>
        <div class="breadcrumb">Administrar / Catálogo</div>
        <h1>Provedores e ambientes</h1>
        <p>
          Conheça as fontes de dados e os ambientes autorizados para sua
          identidade.
        </p>
      </div>
      <div class="button-group">
        <dl-button (pressed)="load()" [busy]="loading()">Atualizar</dl-button>
        @if (session.can("ENVIRONMENT_MANAGE")) {
          <dl-button appearance="primary" (pressed)="newEnvironment()"
            ><dl-icon name="add" /> Novo ambiente</dl-button
          >
        }
      </div>
    </div>
    <dl-notice [message]="error()" /><dl-notice
      kind="info"
      [message]="message()"
    />
    <section class="panel">
      <div class="panel-heading">
        <h2>
          Ambientes acessíveis
          <span class="count">{{ environments().length }}</span>
        </h2>
        <span class="muted">Até 500 ambientes autorizados</span>
      </div>
      <dl-table
        [rows]="environments()"
        [columns]="columns"
        [interactive]="true"
        (selected)="selectEnvironment($event)"
        caption="Ambientes autorizados"
        emptyTitle="Nenhum ambiente acessível"
        emptyMessage="Um administrador pode cadastrar ambientes e conceder acesso aos usuários."
      />
    </section>
    <div class="catalog-grid">
      <section class="panel section-content">
        <h2>Provedores</h2>
        <p class="muted">
          Catálogo padrão de provedores.
        </p>
        @for (provider of providers(); track provider["id"]) {
          <article class="provider-tile">
            <div class="provider-identity">
              <dl-provider [value]="provider['id']" /><span
                class="provider-availability"
                [class.available]="provider['collectionSupported']"
                >{{
                  provider["collectionSupported"]
                    ? "Coleta disponível"
                    : "Coleta ainda não disponível"
                }}</span
              >
            </div>
          </article>
        }
      </section>
      <section class="panel section-content">
        <h2>Domínios disponíveis</h2>
        <p class="muted">Explore o inventário por tipo de recurso.</p>
        <div class="domain-links">
          @for (domain of domains(); track domain) {
            <a routerLink="/inventario" [queryParams]="{ domain: domain }">{{
              domainLabels[domain] || domain
            }}</a>
          }
        </div>
      </section>
    </div>
    @if (selected()) {
      <dl-modal title="Configuração do ambiente" [wide]="true" (closed)="selected.set(null)"
        ><p><dl-provider [value]="selected()?.['provider_id']" /></p>
        <h2>{{ selected()?.["name"] }}</h2><p class="muted">{{ selected()?.["base_url"] }}</p><a
          class="primary-link"
          routerLink="/inventario"
          [queryParams]="{ environment: selected()?.['id'] }"
          >Explorar inventário deste ambiente</a
        >
        @if(session.can('ENVIRONMENT_MANAGE')) { <section class="section-content"><h3>Credencial da API clássica</h3><dl-credential-picker [(ngModel)]="selectedCredentialId" kind="API_TOKEN"/><dl-button [disabled]="!selectedCredentialId||saving()" [busy]="saving()" (pressed)="bindCredential()">Atualizar credencial do ambiente</dl-button></section> }
        @if (selected()?.['provider_id'] === 'DYNATRACE' && selected()?.['enabled'] !== false) {
          <dl-kubernetes-connection [environmentId]="$any(selected()?.['id'])" [baseUrl]="$any(selected()?.['base_url'])" (prepared)="load()" />
        }
        </dl-modal>
    }
    @if (editor()) {
      <dl-modal title="Cadastrar ambiente" (closed)="editor.set(false)"
        ><form class="form-stack" #environmentForm="ngForm" (ngSubmit)="save()">
          <div class="environment-provider">
            <span class="muted small">Provedor</span
            ><dl-provider value="DYNATRACE" />
          </div>
          <dl-input
            label="Nome do tenant"
            name="tenantName"
            [(ngModel)]="form.tenantName"
            [required]="true"
          /><dl-input
            label="Nome do ambiente"
            name="name"
            [(ngModel)]="form.name"
            [required]="true"
            placeholder="Ex.: Produção"
          /><dl-input
            label="URL do ambiente"
            name="baseUrl"
            [(ngModel)]="form.baseUrl"
            [required]="true"
            type="url"
            placeholder="https://seu-ambiente.live.dynatrace.com"
            hint="O host deve estar autorizado na configuração do serviço."
          /><dl-credential-picker name="credentialId" [(ngModel)]="form.credentialId" kind="API_TOKEN" label="Credencial da API clássica" />
          <dl-notice [message]="formError()" /><dl-button
            appearance="primary"
            type="submit"
            [busy]="saving()"
            [disabled]="environmentForm.invalid || saving() || !form.credentialId"
            >Cadastrar ambiente</dl-button
          >
        </form></dl-modal
      >
    }`,
})
export class CatalogComponent {
  private readonly api = inject(ApiService);
  private readonly catalog = inject(CatalogService);
  private readonly route = inject(ActivatedRoute, {optional:true});
  public readonly session = inject(SessionService);
  public readonly domainLabels = DOMAIN_LABELS;
  public readonly environments = signal<Row[]>([]);
  public readonly providers = signal<Row[]>([]);
  public readonly domains = signal<string[]>([]);
  public readonly error = signal("");
  public readonly message = signal("");
  public readonly formError = signal("");
  public readonly editor = signal(false);
  public readonly saving = signal(false);
  public readonly loading = signal(false);
  public readonly selected = signal<Row | null>(null);
  public selectedCredentialId="";
  public form = {
    id: "",
    tenantName: "",
    name: "",
    baseUrl: "",
    credentialId: "",
  };
  public readonly columns: Column[] = [
    { key: "name", label: "Ambiente" },
    { key: "provider_id", label: "Provedor", type: "provider" },
    { key: "base_url", label: "Endereço" },
    { key: "enabled", label: "Habilitado", type: "boolean" },
    { key: "kubernetes_ready", label: "Kubernetes pronto", type: "boolean" },
  ];
  public constructor() {
    this.load();
  }
  public load(): void {
    this.loading.set(true);
    this.error.set("");
    forkJoin({
      environments: this.api.get<Row[]>("/environments"),
      providers: this.api.get<Row[]>("/providers"),
      domains: this.api.get<string[]>("/domains"),
    })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (data) => {
          this.environments.set(data.environments);
          this.providers.set(data.providers);
          this.domains.set(data.domains);
          this.catalog.environments.set(data.environments);
          const id=this.selected()?.['id'] ?? this.route?.snapshot?.queryParamMap.get('environment');
          const selected=data.environments.find(row=>row['id']===id);
          if(selected)this.selectEnvironment(selected);
        },
        error: (error) => this.error.set(errorMessage(error)),
      });
  }
  public selectEnvironment(row:Row):void {this.selectedCredentialId=String(row['credential_id']??'');this.selected.set(row);}
  public bindCredential():void {
    const id=this.selected()?.['id'];if(!id||!this.selectedCredentialId||!this.session.can('ENVIRONMENT_MANAGE'))return;
    this.saving.set(true);this.api.put('/environments/'+id+'/credential',{credentialId:this.selectedCredentialId}).subscribe({next:()=>{this.saving.set(false);this.selected.set(null);this.selectedCredentialId='';this.message.set('Credencial do ambiente atualizada.');this.load();},error:e=>{this.saving.set(false);this.error.set(errorMessage(e));}});
  }
  public newEnvironment(): void {
    this.form = {
      id: crypto.randomUUID(),
      tenantName: "",
      name: "",
      baseUrl: "",
      credentialId: "",
    };
    this.formError.set("");
    this.editor.set(true);
  }
  public save(): void {
    this.saving.set(true);
    this.formError.set("");
    this.api
      .post("/environments", this.form)
      .pipe(finalize(() => this.saving.set(false)))
      .subscribe({
        next: () => {
          this.editor.set(false);
          this.message.set(
            "Ambiente cadastrado. Você já pode configurar as coletas.",
          );
          this.load();
        },
        error: (error) => this.formError.set(errorMessage(error)),
      });
  }
}
