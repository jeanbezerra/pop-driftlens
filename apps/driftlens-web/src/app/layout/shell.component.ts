import {
  ChangeDetectionStrategy,
  Component,
  inject,
  signal,
  computed,
} from "@angular/core";
import {
  Router,
  NavigationEnd,
  RouterLink,
  RouterLinkActive,
  RouterOutlet,
} from "@angular/router";
import { SessionService } from "../core/session.service";
import { AuthService } from "../core/auth.service";
import { CatalogService } from "../core/catalog.service";
import { IconComponent } from "../shared/icon.component";
import { takeUntilDestroyed } from "@angular/core/rxjs-interop";
import { NAVIGATION } from "./navigation";

@Component({
  selector: "dl-shell",
  standalone: true,
  imports: [RouterOutlet, RouterLink, RouterLinkActive, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: ` <a class="skip-link" href="#main-content">Ir para o conteúdo</a>
    <div class="app-shell" [class.nav-open]="mobileNav()">
      @if (mobileNav()) {
        <button
          class="nav-backdrop"
          aria-label="Fechar navegação"
          (click)="mobileNav.set(false)"
        ></button>
      }
      <aside class="sidebar" (keydown.escape)="mobileNav.set(false)">
        <a class="brand" routerLink="/visao-geral"
          ><span class="brand-mark" aria-hidden="true">D</span
          ><span>DriftLens</span></a
        >
        <div class="workspace">
          <span class="workspace-icon">{{ initials() }}</span>
          <div>
            <strong>Meu workspace</strong
            ><span>{{ session.identity()?.roles?.join(" · ") }}</span>
          </div>
        </div>
        <nav aria-label="Navegação principal">
          @for (area of navigation(); track area.id) {
            <section
              class="nav-area"
              [attr.aria-labelledby]="'nav-area-' + area.id"
            >
              <h2 class="nav-heading" [id]="'nav-area-' + area.id">
                {{ area.label }}
              </h2>
              @for (topic of area.topics; track topic.id) {
                <details
                  class="nav-topic"
                  [open]="expandedTopics().has(topic.id)"
                  (toggle)="toggleTopic(topic.id, $event)"
                >
                  <summary>
                    <dl-icon [name]="topic.icon" /><span>{{ topic.label }}</span
                    ><dl-icon class="nav-chevron" name="chevron" />
                  </summary>
                  <ul class="nav-resources">
                    @for (item of topic.items; track item.path) {
                      <li>
                        <a
                          [routerLink]="item.path"
                          routerLinkActive="active"
                          ariaCurrentWhenActive="page"
                          (click)="mobileNav.set(false)"
                          ><dl-icon [name]="item.icon" /><span>{{
                            item.label
                          }}</span></a
                        >
                      </li>
                    }
                  </ul>
                </details>
              }
            </section>
          }
        </nav>
        <div class="sidebar-footer">
          <a routerLink="/minha-conta"
            ><span class="avatar">{{ initials() }}</span>
            <div>
              <strong>{{ session.identity()?.username }}</strong><span
                >Minha conta</span
              >
            </div></a
          ><button aria-label="Sair do portal" (click)="logout()">
            <dl-icon name="exit" />
          </button>
        </div>
      </aside>
      <div class="app-workspace">
        <header class="topbar">
          <button
            class="menu-button"
            aria-label="Abrir navegação"
            [attr.aria-expanded]="mobileNav()"
            (click)="mobileNav.set(!mobileNav())"
          >
            <dl-icon name="grid" />
          </button>
          <a
            class="topbar-avatar"
            routerLink="/minha-conta"
            aria-label="Minha conta"
            >{{ initials() }}</a
          >
        </header>
        <main id="main-content" tabindex="-1"><router-outlet /></main>
        <footer class="page-footer">
          <span>Horários exibidos no seu fuso local</span>
        </footer>
      </div>
    </div>`,
})
export class ShellComponent {
  public readonly session = inject(SessionService);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly catalog = inject(CatalogService);
  public readonly mobileNav = signal(false);
  public readonly expandedTopics = signal<ReadonlySet<string>>(new Set());
  public readonly navigation = computed(() =>
    NAVIGATION.map((area) => ({
      ...area,
      topics: area.topics
        .map((topic) => ({
          ...topic,
          items: topic.items.filter(
            (item) => !item.permission || this.session.can(item.permission),
          ),
        }))
        .filter((topic) => topic.items.length > 0),
    })).filter((area) => area.topics.length > 0),
  );

  public constructor() {
    this.catalog.refresh();
    this.expandActiveTopic(this.router.url);
    this.router.events.pipe(takeUntilDestroyed()).subscribe((event) => {
      if (event instanceof NavigationEnd)
        this.expandActiveTopic(event.urlAfterRedirects);
    });
  }
  public toggleTopic(id: string, event: Event): void {
    const open = (event.target as HTMLDetailsElement).open;
    if (this.expandedTopics().has(id) === open) return;
    this.expandedTopics.update((current) => {
      const next = new Set(current);
      if (open) next.add(id);
      else next.delete(id);
      return next;
    });
  }
  private expandActiveTopic(url: string): void {
    const path = url.split(/[?#]/)[0];
    const active = this.navigation()
      .flatMap((area) => area.topics)
      .find((topic) =>
        topic.items.some(
          (item) => path === item.path || path.startsWith(item.path + "/"),
        ),
      );
    if (active)
      this.expandedTopics.update((current) => new Set([...current, active.id]));
  }
  public initials(): string {
    return (this.session.identity()?.username ?? "DL")
      .slice(0, 2)
      .toUpperCase();
  }
  public logout(): void {
    this.auth.logout().subscribe({
      next: () => void this.router.navigate(["/entrar"]),
      error: () => {
        this.session.clear();
        void this.router.navigate(["/entrar"]);
      },
    });
  }
}
