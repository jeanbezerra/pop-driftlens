import {
  ChangeDetectionStrategy,
  Component,
  inject,
  signal,
} from "@angular/core";
import { FormsModule } from "@angular/forms";
import { Router } from "@angular/router";
import { forkJoin, finalize } from "rxjs";
import { ApiService, errorMessage } from "../../core/api.service";
import { CatalogService } from "../../core/catalog.service";
import { Identity, Row, text } from "../../core/models";
import { SessionService } from "../../core/session.service";
import {
  ButtonComponent,
  Column,
  InputComponent,
  ModalComponent,
  NoticeComponent,
  TableComponent,
} from "../../shared/ui";

@Component({
  selector: "dl-users",
  standalone: true,
  imports: [
    FormsModule,
    ButtonComponent,
    InputComponent,
    ModalComponent,
    NoticeComponent,
    TableComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: ` <div class="page-heading">
      <div>
        <div class="breadcrumb">Administrar / Acesso</div>
        <h1>Usuários e papéis</h1>
        <p>
          Gerencie o acesso ao tenant e aos ambientes com permissões explícitas.
        </p>
      </div>
      <div class="button-group">
        <dl-button (pressed)="load()" [busy]="loading()">Atualizar</dl-button
        ><dl-button appearance="primary" (pressed)="create()"
          >Novo usuário</dl-button
        >
      </div>
    </div>
    <dl-notice [message]="error()" /><dl-notice
      kind="info"
      [message]="message()"
    />
    <section class="panel">
      <div class="panel-heading">
        <h2>
          Usuários do tenant <span class="count">{{ users().length }}</span>
        </h2>
        <span class="muted">Listagem limitada a 200 usuários</span>
      </div>
      <dl-table
        [rows]="users()"
        [columns]="columns"
        [interactive]="true"
        (selected)="edit($event)"
        caption="Usuários e permissões"
      />
    </section>
    <section class="panel section-content">
      <h2>Matriz de papéis e permissões</h2>
      <p class="muted">
        Os papéis são definidos pelo serviço. O portal administra suas
        associações aos usuários.
      </p>
      <dl-table
        [rows]="roles()"
        [columns]="roleColumns"
        caption="Matriz vigente de papéis e permissões"
      />
    </section>
    @if (editor()) {
      <dl-modal
        [title]="editingId ? 'Editar acesso do usuário' : 'Novo usuário'"
        (closed)="close()"
        ><form class="form-stack" #userForm="ngForm" (ngSubmit)="save()">
          @if (!editingId) {
            <dl-input
              label="Nome do usuário"
              name="username"
              [(ngModel)]="form.username"
              [required]="true"
              hint="De 3 a 100 caracteres: letras, números, ponto, _, @ ou hífen."
            /><dl-input
              label="Senha inicial"
              name="password"
              [(ngModel)]="form.password"
              [required]="true"
              [minlength]="12"
              type="password"
              autocomplete="new-password"
              hint="Pelo menos 12 caracteres e no máximo 72 bytes UTF-8."
            />
          } @else {
            <strong>{{ form.username }}</strong><label class="checkbox-field"
              ><input
                type="checkbox"
                name="enabled"
                [(ngModel)]="form.enabled"
              />
              Usuário habilitado</label
            >
          }
          <fieldset>
            <legend>Papéis</legend>
            <div class="choice-list">
              @for (role of roleCodes; track role) {
                <label class="checkbox-field"
                  ><input
                    type="checkbox"
                    [checked]="form.roles.includes(role)"
                    (change)="toggle('roles', role, $event)"
                  />
                  {{ role }}</label
                >
              }
            </div>
          </fieldset>
          <fieldset>
            <legend>Ambientes autorizados</legend>
            <p class="muted small">
              Leitores e operadores precisam de concessões explícitas.
              Administradores acessam os ambientes do próprio tenant.
            </p>
            <div class="choice-list">
              @for (env of catalog.environments(); track env["id"]) {
                <label class="checkbox-field"
                  ><input
                    type="checkbox"
                    [checked]="hasEnvironment(env)"
                    (change)="toggleEnvironment(env, $event)"
                  />
                  {{ env["name"] }}</label
                >
              } @empty {
                <p class="muted">
                  Cadastre um ambiente antes de conceder acesso.
                </p>
              }
            </div>
          </fieldset>
          @if (editingId) {
            <p class="notice">
              Alterar o acesso revoga as sessões anteriores do usuário. O
              serviço protege o último administrador ativo.
            </p>
          }
          <dl-notice [message]="formError()" /><dl-button
            appearance="primary"
            type="submit"
            [disabled]="userForm.invalid || !form.roles.length || saving()"
            [busy]="saving()"
            >{{ editingId ? "Salvar acesso" : "Criar usuário" }}</dl-button
          >
        </form></dl-modal
      >
    }`,
})
export class UsersComponent {
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  public readonly catalog = inject(CatalogService);
  public readonly session = inject(SessionService);
  public readonly roleCodes = ["READER", "OPERATOR", "ADMIN"];
  public readonly users = signal<Row[]>([]);
  public readonly roles = signal<Row[]>([]);
  public readonly loading = signal(false);
  public readonly saving = signal(false);
  public readonly editor = signal(false);
  public readonly error = signal("");
  public readonly message = signal("");
  public readonly formError = signal("");
  public editingId = "";
  public form = {
    username: "",
    password: "",
    enabled: true,
    roles: ["READER"],
    environments: [] as string[],
  };
  public readonly columns: Column[] = [
    { key: "username", label: "Usuário" },
    { key: "roles", label: "Papéis" },
    { key: "enabled", label: "Habilitado", type: "boolean" },
    { key: "environmentNames", label: "Ambientes concedidos" },
  ];
  public readonly roleColumns: Column[] = [
    { key: "code", label: "Papel" },
    { key: "description", label: "Descrição" },
    { key: "permission_code", label: "Permissão" },
  ];
  public constructor() {
    this.load();
  }
  public load(): void {
    this.loading.set(true);
    this.error.set("");
    forkJoin({
      users: this.api.get<Identity[]>("/auth/users"),
      roles: this.api.get<Row[]>("/auth/roles"),
    })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (data) => {
          this.users.set(
            data.users.map((user) => ({
              ...user,
              environmentNames: user.environments.map((id) =>
                this.catalog.environmentName(id),
              ),
            })),
          );
          this.roles.set(data.roles);
        },
        error: (error) => this.error.set(errorMessage(error)),
      });
  }
  public create(): void {
    this.editingId = "";
    this.form = {
      username: "",
      password: "",
      enabled: true,
      roles: ["READER"],
      environments: [],
    };
    this.formError.set("");
    this.editor.set(true);
  }
  public edit(row: Row): void {
    this.editingId = text(row, "id");
    this.form = {
      username: text(row, "username"),
      password: "",
      enabled: !!row["enabled"],
      roles: Array.isArray(row["roles"]) ? ([...row["roles"]] as string[]) : [],
      environments: Array.isArray(row["environments"])
        ? ([...row["environments"]] as string[])
        : [],
    };
    this.formError.set("");
    this.editor.set(true);
  }
  public close(): void {
    this.form.password = "";
    this.editor.set(false);
  }
  public hasEnvironment(row: Row): boolean {
    return this.form.environments.includes(text(row, "id"));
  }
  public toggleEnvironment(row: Row, event: Event): void {
    this.toggle("environments", text(row, "id"), event);
  }
  public toggle(
    field: "roles" | "environments",
    value: string,
    event: Event,
  ): void {
    this.form[field] = (event.target as HTMLInputElement).checked
      ? [...new Set([...this.form[field], value])]
      : this.form[field].filter((v) => v !== value);
  }
  public save(): void {
    if (
      !this.editingId &&
      (!/^[a-zA-Z0-9][a-zA-Z0-9._@-]{2,99}$/.test(this.form.username) ||
        this.form.password.length < 12 ||
        new TextEncoder().encode(this.form.password).length > 72)
    ) {
      this.formError.set(
        "Verifique o formato do usuário e os limites da senha.",
      );
      return;
    }
    this.saving.set(true);
    this.formError.set("");
    const id = this.editingId;
    const body = id
      ? {
          enabled: this.form.enabled,
          roles: this.form.roles,
          environments: this.form.environments,
        }
      : {
          username: this.form.username,
          password: this.form.password,
          roles: this.form.roles,
          environments: this.form.environments,
        };
    const request = id
      ? this.api.put("/auth/users/" + encodeURIComponent(id), body)
      : this.api.post("/auth/users", body);
    request
      .pipe(
        finalize(() => {
          this.saving.set(false);
          this.form.password = "";
        }),
      )
      .subscribe({
        next: () => {
          this.close();
          if (id === this.session.identity()?.id) {
            this.session.clear();
            void this.router.navigate(["/entrar"], {
              queryParams: { expirada: "1" },
            });
          } else {
            this.message.set("Acesso do usuário salvo.");
            this.load();
          }
        },
        error: (error) => this.formError.set(errorMessage(error)),
      });
  }
}
