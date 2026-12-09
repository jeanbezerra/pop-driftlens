import {
  ChangeDetectionStrategy,
  Component,
  inject,
  signal,
} from "@angular/core";
import { FormsModule } from "@angular/forms";
import { ActivatedRoute, Router } from "@angular/router";
import { finalize } from "rxjs";
import { ApiService, errorMessage } from "../../core/api.service";
import { AuthService } from "../../core/auth.service";
import { Identity } from "../../core/models";
import { SessionService } from "../../core/session.service";
import {
  ButtonComponent,
  InputComponent,
  JsonComponent,
  NoticeComponent,
} from "../../shared/ui";

@Component({
  selector: "dl-account",
  standalone: true,
  imports: [
    FormsModule,
    ButtonComponent,
    InputComponent,
    JsonComponent,
    NoticeComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: ` <div class="page-heading">
      <div>
        <div class="breadcrumb">Workspace / Minha conta</div>
        <h1>Minha conta</h1>
        <p>Consulte sua identidade, permissões e dados de acesso.</p>
      </div>
      @if (!session.external()) {
        <dl-button (pressed)="refresh()">Atualizar identidade</dl-button>
      }
    </div>
    <dl-notice [message]="error()" />
    @if (configured) {
      <dl-notice
        kind="info"
        message="Administrador criado. Guarde o identificador do tenant abaixo: ele será necessário nos próximos logins."
      />
    }
    <div class="account-grid">
      <section class="panel section-content">
        <h2>{{ session.identity()?.username }}</h2>
        <dl class="definition-list">
          <dt>Tenant</dt>
          <dd>
            <code>{{ session.identity()?.tenantId }}</code>
          </dd>
          <dt>Papéis</dt>
          <dd>{{ session.identity()?.roles?.join(", ") }}</dd>
          <dt>Modo de acesso</dt>
          <dd>
            {{ session.external() ? "Provedor externo" : "Autenticação local" }}
          </dd>
        </dl>
        <details class="data-details">
          <summary>Permissões e ambientes</summary>
          <dl-json [value]="session.identity()" />
        </details>
      </section>
      @if (!session.external()) {
        <section class="panel section-content">
          <h2>Alterar senha</h2>
          <p class="muted">
            A alteração encerra suas sessões atuais. Você precisará entrar
            novamente.
          </p>
          <form
            class="form-stack"
            #passwordForm="ngForm"
            (ngSubmit)="changePassword()"
          >
            <dl-input
              label="Senha atual"
              type="password"
              name="currentPassword"
              [(ngModel)]="currentPassword"
              autocomplete="current-password"
              [required]="true"
            /><dl-input
              label="Nova senha"
              type="password"
              name="newPassword"
              [(ngModel)]="newPassword"
              autocomplete="new-password"
              [required]="true"
              [minlength]="12"
            /><dl-input
              label="Confirme a nova senha"
              type="password"
              name="confirmation"
              [(ngModel)]="confirmation"
              autocomplete="new-password"
              [required]="true"
            /><dl-button
              appearance="primary"
              type="submit"
              [disabled]="passwordForm.invalid || busy()"
              [busy]="busy()"
              >Alterar senha e sair</dl-button
            >
          </form>
        </section>
      }
    </div>`,
})
export class AccountComponent {
  public readonly session = inject(SessionService);
  private readonly api = inject(ApiService);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  public readonly configured =
    inject(ActivatedRoute).snapshot.queryParamMap.has("configurado");
  public readonly busy = signal(false);
  public readonly error = signal("");
  public currentPassword = "";
  public newPassword = "";
  public confirmation = "";
  public refresh(): void {
    this.api.get<Identity>("/auth/me").subscribe({
      next: (identity) => this.session.identity.set(identity),
      error: (error) => this.error.set(errorMessage(error)),
    });
  }
  public changePassword(): void {
    if (this.newPassword !== this.confirmation) {
      this.error.set("A confirmação precisa ser igual à nova senha.");
      return;
    }
    if (
      this.newPassword.length < 12 ||
      new TextEncoder().encode(this.newPassword).length > 72
    ) {
      this.error.set(
        "Use pelo menos 12 caracteres e no máximo 72 bytes UTF-8.",
      );
      return;
    }
    this.busy.set(true);
    this.error.set("");
    this.auth
      .changePassword({
        currentPassword: this.currentPassword,
        newPassword: this.newPassword,
      })
      .pipe(
        finalize(() => {
          this.busy.set(false);
          this.currentPassword = "";
          this.newPassword = "";
          this.confirmation = "";
        }),
      )
      .subscribe({
        next: () => void this.router.navigate(["/entrar"]),
        error: (error) => this.error.set(errorMessage(error)),
      });
  }
}
