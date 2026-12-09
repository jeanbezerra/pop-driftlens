export type Row = Record<string, unknown>;
export interface Page<T = Row> {
  items: T[];
  nextCursor?: string | null;
}
export interface Identity {
  id: string;
  tenantId: string;
  username: string;
  enabled: boolean;
  roles: string[];
  permissions: string[];
  environments: string[];
}
export interface TokenResponse {
  accessToken: string;
  tokenType: string;
  expiresIn: number;
  tenantId: string;
}
export interface LoginRequest {
  tenantId: string;
  username: string;
  password: string;
}
export interface SetupRequest {
  setupToken: string;
  tenantName: string;
  username: string;
  password: string;
}
export type Query = Record<
  string,
  string | number | boolean | null | undefined
>;
export const DOMAINS = [
  "HOST",
  "SERVICE",
  "MONITORING_CONFIGURATION",
  "MANAGEMENT_ZONE",
  "TAG",
  "OWNERSHIP",
  "SLO_CONFIGURATION",
  "ACTIVE_GATE_CONFIGURATION",
  "ALERTING_POLICY",
  "KUBERNETES",
];
export const DOMAIN_LABELS: Record<string, string> = {
  KUBERNETES: "Kubernetes",
  HOST: "Hosts",
  SERVICE: "Serviços",
  MONITORING_CONFIGURATION: "Configurações de monitoramento",
  MANAGEMENT_ZONE: "Zonas de gerenciamento",
  TAG: "Tags",
  OWNERSHIP: "Responsabilidade",
  SLO_CONFIGURATION: "Configurações de SLO",
  ACTIVE_GATE_CONFIGURATION: "ActiveGates",
  ALERTING_POLICY: "Políticas de alerta",
};
export function text(
  row: Row | null | undefined,
  key: string,
  fallback = "",
): string {
  return String(row?.[key] ?? fallback);
}
export function object(value: unknown): Row {
  if (typeof value === "string") {
    try {
      return object(JSON.parse(value));
    } catch {
      return {};
    }
  }
  return value && typeof value === "object" && !Array.isArray(value)
    ? (value as Row)
    : {};
}
export function json(value: unknown): string {
  if (typeof value === "string") {
    try {
      return JSON.stringify(JSON.parse(value), null, 2);
    } catch {
      return value;
    }
  }
  return JSON.stringify(value ?? {}, null, 2);
}
export function parseJson(value: string): Row {
  const result: unknown = JSON.parse(value);
  if (!result || Array.isArray(result) || typeof result !== "object")
    throw new Error("Informe um objeto JSON válido.");
  return result as Row;
}
export function instant(value: string): string | undefined {
  if (!value) return undefined;
  const date = new Date(value);
  if (!Number.isFinite(date.getTime()))
    throw new Error("Informe uma data válida.");
  return date.toISOString();
}
export function localDate(value = new Date()): string {
  const date = new Date(value.getTime() - value.getTimezoneOffset() * 60000);
  return date.toISOString().slice(0, 16);
}
export function arrayResult(value: Row[] | Page): Row[] {
  return Array.isArray(value) ? value : value.items;
}
export function entityName(row: Row): string {
  const payload = object(row["payload"]);
  return String(
    payload["displayName"] ??
      payload["name"] ??
      row["external_id"] ??
      row["name"] ??
      row["id"] ??
      "Entidade",
  );
}
