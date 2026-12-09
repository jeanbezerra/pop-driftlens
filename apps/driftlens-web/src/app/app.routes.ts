import { inject, Component } from "@angular/core";
import { CanActivateFn, Router, RouterLink, Routes } from "@angular/router";
import { SessionService } from "./core/session.service";

export const authenticated: CanActivateFn = () => {
  const session = inject(SessionService);
  return session.token() && session.expiresAt() > Date.now()
    ? true
    : inject(Router).createUrlTree(["/entrar"]);
};
export const manageEnvironments: CanActivateFn = () => inject(SessionService).can("ENVIRONMENT_MANAGE") ? true : inject(Router).createUrlTree(["/sem-acesso"]);
export const administerAccess: CanActivateFn = () =>
  inject(SessionService).can("SECURITY_MANAGE")
    ? true
    : inject(Router).createUrlTree(["/sem-acesso"]);
@Component({
  standalone: true,
  imports: [RouterLink],
  template: `<section class="panel section-content">
    <h1>Acesso não disponível</h1>
    <p>
      Você não tem permissão para acessar esta área. Solicite ao administrador
      os acessos necessários.
    </p>
    <a routerLink="/visao-geral">Voltar à visão geral</a>
  </section>`,
})
export class ForbiddenComponent {}
@Component({
  standalone: true,
  imports: [RouterLink],
  template: `<main class="not-found">
    <h1>Página não encontrada</h1>
    <p>O endereço informado não corresponde a uma página do portal.</p>
    <a routerLink="/visao-geral">Voltar ao portal</a>
  </main>`,
})
export class NotFoundComponent {}
export const routes: Routes = [
  {
    path: "entrar",
    loadComponent: () =>
      import("./features/auth/login.component").then((m) => m.LoginComponent),
  },
  {
    path: "primeiro-acesso",
    data: { mode: "setup" },
    loadComponent: () =>
      import("./features/auth/login.component").then((m) => m.LoginComponent),
  },
  {
    path: "acesso-token",
    data: { mode: "token" },
    loadComponent: () =>
      import("./features/auth/login.component").then((m) => m.LoginComponent),
  },
  {
    path: "",
    canActivate: [authenticated],
    canActivateChild: [authenticated],
    loadComponent: () =>
      import("./layout/shell.component").then((m) => m.ShellComponent),
    children: [
      { path: "", pathMatch: "full", redirectTo: "visao-geral" },
      {
        path: "visao-geral",
        loadComponent: () =>
          import("./features/overview/dashboard.component").then(
            (m) => m.DashboardComponent,
          ),
      },
      {
        path: "inventario",
        loadComponent: () =>
          import("./features/inventory/inventory.component").then(
            (m) => m.InventoryComponent,
          ),
      },
      {
        path: "inventario/:id",
        loadComponent: () =>
          import("./features/inventory/entity.component").then(
            (m) => m.EntityComponent,
          ),
      },
      {
        path: "alteracoes",
        data: { changes: true },
        loadComponent: () =>
          import("./features/inventory/inventory.component").then(
            (m) => m.InventoryComponent,
          ),
      },
      { path: "credenciais", canActivate:[manageEnvironments], loadComponent: () => import("./features/credentials/credentials.component").then(m => m.CredentialsComponent) },
      { path: "kubernetes", loadComponent: () => import("./features/kubernetes/kubernetes.component").then(m => m.KubernetesComponent) },
      {
        path: "coletas",
        loadComponent: () =>
          import("./features/collections/collections.component").then(
            (m) => m.CollectionsComponent,
          ),
      },
      {
        path: "execucoes",
        loadComponent: () =>
          import("./features/executions/executions.component").then(
            (m) => m.ExecutionsComponent,
          ),
      },
      {
        path: "catalogo",
        loadComponent: () =>
          import("./features/catalog/catalog.component").then(
            (m) => m.CatalogComponent,
          ),
      },
      {
        path: "avaliacoes",
        loadComponent: () =>
          import("./features/assessments/assessments.component").then(
            (m) => m.AssessmentsComponent,
          ),
      },
      {
        path: "regras",
        loadComponent: () =>
          import("./features/rules/rules.component").then(
            (m) => m.RulesComponent,
          ),
      },
      {
        path: "normalizacao",
        loadComponent: () =>
          import("./features/policies/policies.component").then(
            (m) => m.PoliciesComponent,
          ),
      },
      {
        path: "indicadores",
        loadComponent: () =>
          import("./features/indicators/indicators.component").then(
            (m) => m.IndicatorsComponent,
          ),
      },
      {
        path: "usuarios",
        canActivate: [administerAccess],
        loadComponent: () =>
          import("./features/admin/users.component").then(
            (m) => m.UsersComponent,
          ),
      },
      {
        path: "minha-conta",
        loadComponent: () =>
          import("./features/account/account.component").then(
            (m) => m.AccountComponent,
          ),
      },
      { path: "sem-acesso", component: ForbiddenComponent },
    ],
  },
  { path: "**", component: NotFoundComponent },
];
