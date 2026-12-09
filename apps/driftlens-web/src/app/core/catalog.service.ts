import { inject, Injectable, signal } from "@angular/core";
import { ApiService } from "./api.service";
import { Row } from "./models";

@Injectable({ providedIn: "root" })
export class CatalogService {
  private readonly api = inject(ApiService);
  public readonly environments = signal<Row[]>([]);
  public refresh(): void {
    this.environments.set([]);
    this.api.get<Row[]>("/environments").subscribe({
      next: (rows) => this.environments.set(rows),
      error: () => this.environments.set([]),
    });
  }
  public environmentName(id: unknown): string {
    return String(
      this.environments().find((e) => e["id"] === id)?.["name"] ?? id ?? "—",
    );
  }
}
