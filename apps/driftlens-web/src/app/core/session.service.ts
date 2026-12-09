import { Injectable, signal } from "@angular/core";
import { Identity } from "./models";

@Injectable({ providedIn: "root" })
export class SessionService {
  public readonly token = signal<string | null>(null);
  public readonly identity = signal<Identity | null>(null);
  public readonly external = signal(false);
  public readonly expiresAt = signal(0);
  public authenticated(): boolean {
    return !!this.token() && this.expiresAt() > Date.now();
  }
  public can(permission: string): boolean {
    return this.identity()?.permissions.includes(permission) ?? false;
  }
  public establish(
    token: string,
    identity: Identity,
    seconds: number,
    external = false,
  ): void {
    this.token.set(token);
    this.identity.set(identity);
    this.expiresAt.set(Date.now() + seconds * 1000);
    this.external.set(external);
  }
  public clear(): void {
    this.token.set(null);
    this.identity.set(null);
    this.expiresAt.set(0);
    this.external.set(false);
  }
}
