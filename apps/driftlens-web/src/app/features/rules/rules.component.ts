import {
  ChangeDetectionStrategy,
  Component,
  inject,
  signal,
} from "@angular/core";
import { FormsModule } from "@angular/forms";
import { finalize } from "rxjs";
import { ApiService, errorMessage } from "../../core/api.service";
import { json, Page, parseJson, Row, text } from "../../core/models";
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

const NEW_DEFINITION =
  '{\n  "path": "/value/enabled",\n  "operator": "EQUALS",\n  "after": false,\n  "classification": "REGRESSION",\n  "criticality": "MEDIUM"\n}';
@Component({
  selector: "dl-rules",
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
        <div class="breadcrumb">Analisar / Regras</div>
        <h1>Regras de avaliação</h1>
        <p>
          Classifique mudanças com regras declarativas e histórico de versões
          preservado.
        </p>
      </div>
      <div class="button-group">
        <dl-button (pressed)="load()" [busy]="loading()">Atualizar</dl-button>
        @if (session.can("ASSESSMENT_MANAGE")) {
          <dl-button appearance="primary" (pressed)="create()"
            >Nova regra</dl-button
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
          Regras disponíveis <span class="count">{{ rows().length }}</span>
        </h2>
      </div>
      <dl-table
        [rows]="rows()"
        [columns]="columns"
        [interactive]="true"
        (selected)="open($event)"
        caption="Regras de avaliação"
      />
      @if (cursor()) {
        <div class="pagination">
          <dl-button (pressed)="load(false)">Mais regras</dl-button>
        </div>
      }
    </section>
    @if (context()) {
      <dl-modal [title]="contextName" (closed)="context.set(null)"
        ><p class="muted">
          Cada alteração cria uma nova versão. Os resultados históricos
          continuam ligados à regra original.
        </p>
        <dl-table
          [rows]="versions()"
          [columns]="versionColumns"
          [interactive]="true"
          (selected)="version.set($event)"
          caption="Versões imutáveis da regra"
        />
        @if (versionCursor()) {
          <dl-button (pressed)="loadVersions(false)">Mais versões</dl-button>
        }
        @if (version()) {
          <h3>Versão selecionada</h3>
          <dl-json [value]="definition(version())" />
        }
        @if (session.can("ASSESSMENT_MANAGE")) {
          <div class="modal-actions">
            <dl-button appearance="primary" (pressed)="edit()">{{
              version()
                ? "Criar versão a partir da selecionada"
                : "Criar nova versão"
            }}</dl-button>
          </div>
        }
      </dl-modal>
    }
    @if (editor()) {
      <dl-modal
        [title]="editingId ? 'Criar nova versão da regra' : 'Nova regra'"
        (closed)="editor.set(false)"
        ><form class="form-stack" #ruleForm="ngForm" (ngSubmit)="save()">
          <dl-input
            label="Nome da regra"
            name="ruleName"
            [(ngModel)]="form.name"
            [required]="true"
          /><label class="field"
            >Definição declarativa (JSON)<textarea
              name="definition"
              [(ngModel)]="form.definition"
              rows="13"
              spellcheck="false"
              required
            ></textarea
            ><small
              >Informe path (JSON Pointer), operator, classification e
              criticality. EQUALS exige after. Domínio e environmentId são
              opcionais.</small
            ></label
          >
          <details class="field-hint">
            <summary>Operadores e classificações aceitos</summary>
            <p>
              Operadores: EQUALS, ADDED, REMOVED e VERSION_DOWNGRADE.
              Classificações: IMPROVEMENT, REGRESSION, NEUTRAL e UNKNOWN.
              Criticidades: INFORMATIONAL, LOW, MEDIUM, HIGH e CRITICAL.
            </p>
          </details>
          <dl-notice [message]="formError()" /><dl-button
            appearance="primary"
            type="submit"
            [disabled]="ruleForm.invalid || saving()"
            [busy]="saving()"
            >{{ editingId ? "Salvar nova versão" : "Criar regra" }}</dl-button
          >
        </form></dl-modal
      >
    }`,
})
export class RulesComponent {
  private readonly api = inject(ApiService);
  public readonly session = inject(SessionService);
  public readonly rows = signal<Row[]>([]);
  public readonly cursor = signal<string | null>(null);
  public readonly versions = signal<Row[]>([]);
  public readonly versionCursor = signal<string | null>(null);
  public readonly context = signal<Row | null>(null);
  public readonly version = signal<Row | null>(null);
  public readonly editor = signal(false);
  public readonly loading = signal(false);
  public readonly saving = signal(false);
  public readonly error = signal("");
  public readonly message = signal("");
  public readonly formError = signal("");
  public contextName = "";
  public editingId = "";
  private ruleId = "";
  public form = { name: "", definition: NEW_DEFINITION };
  public readonly columns: Column[] = [
    { key: "name", label: "Nome da regra" },
    { key: "id", label: "Identificador" },
  ];
  public readonly versionColumns: Column[] = [
    { key: "version", label: "Versão" },
    { key: "created_at", label: "Criada em", type: "date" },
    { key: "id", label: "Identificador" },
  ];
  public constructor() {
    this.load();
  }
  public load(reset = true): void {
    this.loading.set(true);
    this.error.set("");
    this.api
      .get<Page>("/assessment-rules", {
        limit: 25,
        cursor: reset ? undefined : this.cursor(),
      })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (page) => {
          this.rows.set(reset ? page.items : [...this.rows(), ...page.items]);
          this.cursor.set(page.nextCursor ?? null);
        },
        error: (error) => this.error.set(errorMessage(error)),
      });
  }
  public create(): void {
    this.editingId = "";
    this.form = { name: "", definition: NEW_DEFINITION };
    this.formError.set("");
    this.editor.set(true);
  }
  public open(row: Row): void {
    this.ruleId = text(row, "id");
    this.contextName = text(row, "name");
    this.version.set(null);
    this.versions.set([]);
    this.context.set(row);
    this.loadVersions();
  }
  public loadVersions(reset = true): void {
    this.api
      .get<Page>(
        "/assessment-rules/" + encodeURIComponent(this.ruleId) + "/versions",
        { limit: 25, cursor: reset ? undefined : this.versionCursor() },
      )
      .subscribe({
        next: (page) => {
          this.versions.set(
            reset ? page.items : [...this.versions(), ...page.items],
          );
          this.versionCursor.set(page.nextCursor ?? null);
        },
        error: (error) => this.error.set(errorMessage(error)),
      });
  }
  public definition(row: Row | null): unknown {
    return row?.["definition"];
  }
  public edit(): void {
    this.editingId = this.ruleId;
    this.form = {
      name: this.contextName,
      definition: this.version()
        ? json(this.definition(this.version()))
        : NEW_DEFINITION,
    };
    this.context.set(null);
    this.formError.set("");
    this.editor.set(true);
  }
  public save(): void {
    try {
      const definition = parseJson(this.form.definition);
      if (!String(definition["path"] ?? "").startsWith("/"))
        throw new Error(
          "O campo path deve ser um JSON Pointer iniciado por /.",
        );
      this.saving.set(true);
      this.formError.set("");
      const body = { name: this.form.name.trim(), definition };
      const request = this.editingId
        ? this.api.put(
            "/assessment-rules/" + encodeURIComponent(this.editingId),
            body,
          )
        : this.api.post("/assessment-rules", body);
      request.pipe(finalize(() => this.saving.set(false))).subscribe({
        next: () => {
          this.editor.set(false);
          this.message.set("Regra salva com histórico preservado.");
          this.load();
        },
        error: (error) => this.formError.set(errorMessage(error)),
      });
    } catch (error) {
      this.formError.set(errorMessage(error));
    }
  }
}
