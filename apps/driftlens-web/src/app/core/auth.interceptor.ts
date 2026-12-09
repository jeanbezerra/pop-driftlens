import { HttpInterceptorFn } from "@angular/common/http";
import { inject } from "@angular/core";
import { Router } from "@angular/router";
import { catchError, throwError } from "rxjs";
import { API_ROOT } from "./api.service";
import { SessionService } from "./session.service";

export const authInterceptor: HttpInterceptorFn = (request, next) => {
  const session = inject(SessionService);
  const router = inject(Router);
  const publicRequest =
    request.url === API_ROOT + "/auth/login" ||
    request.url === API_ROOT + "/auth/setup";
  const protectedRequest =
    request.url.startsWith(API_ROOT + "/") && !publicRequest;
  const token = session.token();
  const outgoing =
    protectedRequest && token
      ? request.clone({ setHeaders: { Authorization: `Bearer ${token}` } })
      : request;
  return next(outgoing).pipe(
    catchError((error) => {
      if (protectedRequest && token && error.status === 401) {
        session.clear();
        void router.navigate(["/entrar"], { queryParams: { expirada: "1" } });
      }
      return throwError(() => error);
    }),
  );
};
