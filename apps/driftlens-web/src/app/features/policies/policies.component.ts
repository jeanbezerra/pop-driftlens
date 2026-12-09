import {
  ChangeDetectionStrategy,
  Component,
  inject,
  signal,
} from "@angular/core";
import { FormsModule } from "@angular/forms";
import { finalize } from "rxjs";
import { ApiService, errorMessage } from "../../core/api.service";
import { DOMAINS, DOMAIN_LABELS, Row } from "../../core/models";
import { SessionService } from "../../core/session.service";
import {
  ButtonComponent,
  Column,
  InputComponent,
  JsonComponent,
  ModalComponent,
  NoticeComponent,
  TableComponent,
} from "../../shared/ui";

@Component({
  selector: "dl-policies",
  standalone: true,
  imports: [
    FormsModule,
    ButtonComponent,
    InputComponent,
    JsonComponent,
    ModalComponent,
    NoticeComponent,
    TableComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: ` <div class="page-heading">
      <div>
        <div class="breadcrumb">Analisar / Normalização</div>
        <h1>Normalização</h1>
        <p>
          Controle quais propriedades são consideradas nas comparações de cada
          domínio.
        </p>
      </div>
      @if (session.can("NORMALIZATION_MANAGE")) {
        <dl-button appearance="primary" (pressed)="create()"
          >Nova política</dl-button
        >
      }
    </div>
    <form class="filter-panel inline-form" (ngSubmit)="load()">
      <label class="field"
        >Domínio<select name="domain" [(ngModel)]="domain">
          @for (d of domains; track d) {
            <option [value]="d">{{ domainLabels[d] }}</option>
          }
        </select></label
      ><dl-button type="submit" [busy]="loading()"
        >Consultar políticas</dl-button
      >
    </form>
    <dl-notice [message]="error()" /><dl-notice
      kind="info"
      [message]="message()"
    />
    <section class="panel">
      <div class="panel-heading">
        <h2>Políticas de {{ domainLabels[loadedDomain()] }}</h2>
        <span class="muted">Versões imutáveis</span>
      </div>
      <dl-table
        [rows]="rows()"
        [columns]="columns"
        [interactive]="true"
        (selected)="selected.set($event)"
        caption="Políticas de normalização"
        emptyTitle="Nenhuma política personalizada"
        emptyMessage="O serviço utiliza o normalizador padrão até que uma política seja cadastrada."
      />
    </section>
    @if (selected()) {
      <dl-modal title="Definição da política" (closed)="selected.set(null)"
        ><dl-json [value]="selected()"
      /></dl-modal>
    }
    @if (editor()) {
      <dl-modal
        title="Criar política de normalização"
        (closed)="editor.set(false)"
        ><form class="form-stack" #policyForm="ngForm" (ngSubmit)="save()">
          <p>
            Domínio: <strong>{{ domainLabels[loadedDomain()] }}</strong>. A nova
            política será identificada por uma versão única.
          </p>
          <dl-input
            label="Versão da política"
            name="version"
            [(ngModel)]="form.version"
            [required]="true"
            placeholder="Ex.: 2.0"
          />
          <div class="form-grid">
            <label class="field"
              >Caminhos incluídos<textarea
                name="included"
                [(ngModel)]="form.included"
                rows="4"
                placeholder="Um caminho por linha"
              ></textarea></label
            ><label class="field"
              >Caminhos excluídos<textarea
                name="excluded"
                [(ngModel)]="form.excluded"
                rows="4"
                placeholder="Um caminho por linha"
              ></textarea></label
            ><label class="field"
              >Caminhos de timestamps<textarea
                name="timestamps"
                [(ngModel)]="form.timestampPaths"
                rows="4"
                placeholder="Um caminho por linha"
              ></textarea></label
            ><label class="field"
              >Caminhos sem ordem relevante<textarea
                name="unordered"
                [(ngModel)]="form.unorderedPaths"
                rows="4"
                placeholder="Um caminho por linha"
              ></textarea>
            </label>
          </div>
          <p class="muted small">
            Alterar o normalizador pode gerar uma mudança técnica, separada de
            uma regressão estrutural.
          </p>
          <dl-notice [message]="formError()" /><dl-button
            appearance="primary"
            type="submit"
            [disabled]="policyForm.invalid || saving()"
            [busy]="saving()"
            >Criar política</dl-button
          >
        </form></dl-modal
      >
    }`,
})
export class PoliciesComponent {
  private readonly api = inject(ApiService);
  public readonly session = inject(SessionService);
  public readonly domains = DOMAINS;
  public readonly domainLabels = DOMAIN_LABELS;
  public domain = "HOST";
  public readonly loadedDomain = signal("HOST");
  public readonly rows = signal<Row[]>([]);
  public readonly selected = signal<Row | null>(null);
  public readonly editor = signal(false);
  public readonly loading = signal(false);
  public readonly saving = signal(false);
  public readonly error = signal("");
  public readonly message = signal("");
  public readonly formError = signal("");
  public form = {
    version: "",
    included: "",
    excluded: "",
    timestampPaths: "",
    unorderedPaths: "",
  };
  public readonly columns: Column[] = [
    { key: "version", label: "Versão" },
    { key: "included_paths", label: "Incluídos" },
    { key: "excluded_paths", label: "Excluídos" },
    { key: "timestamp_paths", label: "Timestamps" },
    { key: "unordered_paths", label: "Sem ordem" },
  ];
  public constructor() {
    this.load();
  }
  public load(): void {
    const domain = this.domain;
    this.loading.set(true);
    this.error.set("");
    this.api
      .get<Row[]>("/normalization-policies/" + domain)
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (rows) => {
          this.loadedDomain.set(domain);
          this.rows.set(rows);
        },
        error: (error) => this.error.set(errorMessage(error)),
      });
  }
  public create(): void {
    this.form = {
      version: "",
      included: "",
      excluded: "",
      timestampPaths: "",
      unorderedPaths: "",
    };
    this.formError.set("");
    this.editor.set(true);
  }
  public save(): void {
    const paths = (value: string): string[] => [
      ...new Set(
        value
          .split("\n")
          .map((v) => v.trim())
          .filter(Boolean),
      ),
    ];
    const body = {
      version: this.form.version.trim(),
      included: paths(this.form.included),
      excluded: paths(this.form.excluded),
      timestampPaths: paths(this.form.timestampPaths),
      unorderedPaths: paths(this.form.unorderedPaths),
    };
    this.saving.set(true);
    this.formError.set("");
    this.api
      .post("/normalization-policies/" + this.loadedDomain(), body)
      .pipe(finalize(() => this.saving.set(false)))
      .subscribe({
        next: () => {
          this.editor.set(false);
          this.message.set("Nova política de normalização criada.");
          this.domain = this.loadedDomain();
          this.load();
        },
        error: (error) => this.formError.set(errorMessage(error)),
      });
  }
}
