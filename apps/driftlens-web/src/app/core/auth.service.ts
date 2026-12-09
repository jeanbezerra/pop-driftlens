import { HttpErrorResponse } from "@angular/common/http";
import { inject, Injectable } from "@angular/core";
import { catchError, Observable, of, switchMap, throwError, tap } from "rxjs";
import { ApiService } from "./api.service";
import { Identity, LoginRequest, SetupRequest, TokenResponse } from "./models";
import { SessionService } from "./session.service";

@Injectable({ providedIn: "root" })
export class AuthService {
  private readonly api = inject(ApiService);
  public readonly session = inject(SessionService);
  public login(body: LoginRequest): Observable<Identity> {
    return this.api
      .post<TokenResponse>("/auth/login", body)
      .pipe(switchMap((token) => this.complete(token)));
  }
  public setup(body: SetupRequest): Observable<Identity> {
    return this.api
      .post<TokenResponse>("/auth/setup", body)
      .pipe(switchMap((token) => this.complete(token)));
  }
  private complete(token: TokenResponse): Observable<Identity> {
    this.session.token.set(token.accessToken);
    return this.api.get<Identity>("/auth/me").pipe(
      tap((identity) =>
        this.session.establish(token.accessToken, identity, token.expiresIn),
      ),
      catchError((error) => {
        this.session.clear();
        return throwError(() => error);
      }),
    );
  }
  public accessWithToken(token: string): Observable<Identity> {
    let claims: Record<string, unknown>;
    try {
      const part = token.split(".")[1];
      claims = JSON.parse(atob(part.replace(/-/g, "+").replace(/_/g, "/")));
    } catch {
      return throwError(() => new Error("Informe um token JWT válido."));
    }
    const remaining = Number(claims["exp"]) - Math.floor(Date.now() / 1000);
    if (!Number.isFinite(remaining) || remaining <= 0)
      return throwError(
        () => new Error("Este token está expirado. Solicite um novo token."),
      );
    this.session.token.set(token);
    return this.api.get("/providers").pipe(
      switchMap(() =>
        this.api.get<Identity>("/auth/me").pipe(
          catchError((error) => {
            if (!(error instanceof HttpErrorResponse) || error.status !== 404)
              return throwError(() => error);
            const roles = Array.isArray(claims["roles"])
              ? (claims["roles"] as string[])
              : [];
            const permissions = [
              "API_READ",
              ...(roles.some((r) => r === "OPERATOR" || r === "ADMIN")
                ? ["COLLECTION_WRITE"]
                : []),
              ...(roles.includes("ADMIN")
                ? [
                    "ENVIRONMENT_MANAGE",
                    "NORMALIZATION_MANAGE",
                    "ASSESSMENT_MANAGE",
                    "DELETION_CONFIRM",
                  ]
                : []),
            ];
            return of({
              id: String(claims["sub"] ?? ""),
              username: String(claims["sub"] ?? "Usuário externo"),
              tenantId: String(claims["tenant_id"] ?? ""),
              enabled: true,
              roles,
              permissions,
              environments: Array.isArray(claims["environments"])
                ? (claims["environments"] as string[])
                : [],
            });
          }),
        ),
      ),
      tap((identity) =>
        this.session.establish(
          token,
          identity,
          remaining,
          !identity.permissions.includes("SECURITY_MANAGE") &&
            !("token_version" in claims),
        ),
      ),
      catchError((error) => {
        this.session.clear();
        return throwError(() => error);
      }),
    );
  }
  public logout(): Observable<void> {
    return (
      this.session.external()
        ? of(undefined)
        : this.api.post<void>("/auth/logout")
    ).pipe(tap(() => this.session.clear()));
  }
  public changePassword(body: {
    currentPassword: string;
    newPassword: string;
  }): Observable<void> {
    return this.api
      .put<void>("/auth/password", body)
      .pipe(tap(() => this.session.clear()));
  }
}
