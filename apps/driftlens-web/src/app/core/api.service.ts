import {
  HttpClient,
  HttpErrorResponse,
  HttpParams,
} from "@angular/common/http";
import { inject, Injectable } from "@angular/core";
import { Observable } from "rxjs";
import { Query } from "./models";

export const API_ROOT = "/pop-driftlens-svc/api/v1";
@Injectable({ providedIn: "root" })
export class ApiService {
  private readonly http = inject(HttpClient);
  public get<T>(path: string, query: Query = {}): Observable<T> {
    let params = new HttpParams();
    for (const [key, value] of Object.entries(query))
      if (value !== "" && value !== null && value !== undefined)
        params = params.set(key, String(value));
    return this.http.get<T>(API_ROOT + path, { params });
  }
  public post<T>(path: string, body: unknown = {}): Observable<T> {
    return this.http.post<T>(API_ROOT + path, body);
  }
  public put<T>(path: string, body: unknown): Observable<T> {
    return this.http.put<T>(API_ROOT + path, body);
  }
  public reprocess(after?: string, limit = 100): Observable<{ runId: string }> {
    return this.http.post<{ runId: string }>(
      API_ROOT + "/assessments/reprocess",
      {},
      { params: { ...(after ? { after } : {}), limit } },
    );
  }
}
export function errorMessage(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    if (error.status === 0)
      return "Não foi possível conectar ao serviço. Verifique se a API está em execução e tente novamente.";
    if (error.status === 401)
      return "Credenciais inválidas ou sessão expirada. Entre novamente.";
    if (error.status === 403)
      return "Você não tem permissão para esta ação ou ambiente.";
    if (error.status === 429)
      return "Muitas solicitações. Aguarde um momento e tente novamente.";
    const detail = error.error?.detail;
    if (detail === "Invalid credentials")
      return "Credenciais inválidas. Verifique os dados informados.";
    if (error.status === 409)
      return (
        detail ||
        "A operação conflita com o estado atual. Atualize os dados antes de tentar novamente."
      );
    return (
      detail ||
      error.error?.title ||
      `O serviço retornou um erro (${error.status}). Tente novamente.`
    );
  }
  return error instanceof Error
    ? error.message
    : "Não foi possível concluir a operação.";
}
