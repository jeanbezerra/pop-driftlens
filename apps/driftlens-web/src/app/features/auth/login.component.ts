import {
  ChangeDetectionStrategy,
  Component,
  inject,
  signal,
} from "@angular/core";
import { FormsModule } from "@angular/forms";
import { ActivatedRoute, Router, RouterLink } from "@angular/router";
import { finalize } from "rxjs";
import { AuthService } from "../../core/auth.service";
import { errorMessage } from "../../core/api.service";
import {
  ButtonComponent,
  InputComponent,
  NoticeComponent,
} from "../../shared/ui";

@Component({
  standalone: true,
  selector: "dl-login",
  imports: [
    FormsModule,
    RouterLink,
    ButtonComponent,
    InputComponent,
    NoticeComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: ` <main class="auth-layout">
    <section class="auth-form-panel" aria-labelledby="login-title">
      <div class="auth-form-content">
        <a class="brand auth-brand" routerLink="/entrar"
          ><span class="brand-mark" aria-hidden="true">D</span
          ><span>DriftLens</span></a
        >
        <h1 id="login-title">
          {{
            setup
              ? "Primeiro acesso"
              : tokenMode
                ? "Acesso com token"
                : "Entrar"
          }}
        </h1>
        @if (expired) {
          <dl-notice
            kind="info"
            message="Sua sessão expirou. Entre novamente para continuar."
          />
        }
        <dl-notice [message]="error()" />
        <form #loginForm="ngForm" (ngSubmit)="submit()" class="form-stack">
          @if (tokenMode) {
            <label class="field"
              >Token de acesso<textarea
                name="token"
                [(ngModel)]="token"
                required
                rows="5"
                spellcheck="false"
                autocomplete="off"
                placeholder="Cole seu JWT"
              ></textarea>
            </label>
          } @else {
            @if (setup) {
              <dl-input
                label="Código de configuração inicial"
                name="setupToken"
                [(ngModel)]="setupToken"
                [required]="true"
                type="password"
                hint="Use o código fornecido pelo administrador do serviço."
              /><dl-input
                label="Nome do tenant"
                name="tenantName"
                [(ngModel)]="tenantName"
                [required]="true"
                placeholder="Sua organização"
              />
            } @else {
              <dl-input
                label="Identificador do tenant"
                name="tenantId"
                [(ngModel)]="tenantId"
                [required]="true"
                placeholder="xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx"
                hint="Disponível com o administrador da sua organização."
              />
            }
            <dl-input
              label="Usuário"
              name="username"
              [(ngModel)]="username"
              [required]="true"
              autocomplete="username"
              placeholder="seu.usuario"
            />
            <dl-input
              label="Senha"
              name="password"
              [(ngModel)]="password"
              [required]="true"
              type="password"
              [autocomplete]="setup ? 'new-password' : 'current-password'"
              [minlength]="setup ? 12 : null"
              [hint]="
                setup
                  ? 'Pelo menos 12 caracteres e no máximo 72 bytes UTF-8.'
                  : ''
              "
            />
          }
          <dl-button
            appearance="primary"
            type="submit"
            [disabled]="loginForm.invalid || busy()"
            [busy]="busy()"
            >{{ setup ? "Criar administrador" : "Entrar" }}</dl-button
          >
        </form>
        <div class="auth-links">
          @if (setup || tokenMode) {
            <a routerLink="/entrar">Voltar para o login</a>
          } @else {
            <span
              >É o primeiro acesso?
              <a routerLink="/primeiro-acesso"
                >Configurar primeiro acesso</a
              ></span
            ><a routerLink="/acesso-token">Entrar com token</a>
          }
        </div>
      </div>
    </section>
  </main>`,
})
export class LoginComponent {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  public readonly setup = this.route.snapshot.data["mode"] === "setup";
  public readonly tokenMode = this.route.snapshot.data["mode"] === "token";
  public readonly expired = !!this.route.snapshot.queryParamMap.get("expirada");
  public readonly busy = signal(false);
  public readonly error = signal("");
  public tenantId = "";
  public username = "";
  public password = "";
  public setupToken = "";
  public tenantName = "";
  public token = "";
  public submit(): void {
    if (this.busy()) return;
    this.error.set("");
    if (
      !this.tokenMode &&
      !this.setup &&
      !/^[\da-f]{8}-[\da-f]{4}-[\da-f]{4}-[\da-f]{4}-[\da-f]{12}$/i.test(
        this.tenantId.trim(),
      )
    ) {
      this.error.set("Informe um identificador de tenant válido.");
      return;
    }
    if (
      this.setup &&
      (this.password.length < 12 ||
        new TextEncoder().encode(this.password).length > 72)
    ) {
      this.error.set(
        "A senha deve ter pelo menos 12 caracteres e no máximo 72 bytes UTF-8.",
      );
      return;
    }
    this.busy.set(true);
    const request = this.tokenMode
      ? this.auth.accessWithToken(this.token.trim())
      : this.setup
        ? this.auth.setup({
            setupToken: this.setupToken.trim(),
            tenantName: this.tenantName.trim(),
            username: this.username.trim(),
            password: this.password,
          })
        : this.auth.login({
            tenantId: this.tenantId.trim(),
            username: this.username.trim(),
            password: this.password,
          });
    request
      .pipe(
        finalize(() => {
          this.busy.set(false);
          this.password = "";
          this.token = "";
          this.setupToken = "";
        }),
      )
      .subscribe({
        next: () =>
          void this.router.navigate(
            [this.setup ? "/minha-conta" : "/visao-geral"],
            this.setup ? { queryParams: { configurado: "1" } } : {},
          ),
        error: (error) => this.error.set(errorMessage(error)),
      });
  }
}
