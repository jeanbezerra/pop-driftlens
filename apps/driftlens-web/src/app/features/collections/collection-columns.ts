export interface CollectionColumn {
  key: string;
  label: string;
  width: number;
  type?:
    | "provider"
    | "date"
    | "status"
    | "boolean"
    | "number"
    | "interval"
    | "actions";
}
export const COLLECTION_COLUMNS: readonly CollectionColumn[] = [
  { key: "domain", label: "Recurso", width: 190 },
  { key: "id", label: "Identificador", width: 290 },
  { key: "provider_id", label: "Provedor", width: 155, type: "provider" },
  { key: "environment_name", label: "Ambiente", width: 165 },
  { key: "enabled", label: "Agendamento", width: 130 },
  { key: "interval_seconds", label: "Intervalo", width: 110, type: "interval" },
  { key: "next_run_at", label: "Programada para", width: 170, type: "date" },
  { key: "last_status", label: "Último resultado", width: 145, type: "status" },
  {
    key: "last_requested_at",
    label: "Solicitada em",
    width: 170,
    type: "date",
  },
  { key: "last_started_at", label: "Iniciada em", width: 170, type: "date" },
  { key: "last_finished_at", label: "Finalizada em", width: 170, type: "date" },
  { key: "last_mode", label: "Modo da execução", width: 190, type: "status" },
  {
    key: "last_processed",
    label: "Itens processados",
    width: 145,
    type: "number",
  },
  { key: "last_pages", label: "Páginas", width: 100, type: "number" },
  {
    key: "last_complete",
    label: "Origem completa",
    width: 145,
    type: "boolean",
  },
  { key: "last_error_code", label: "Código de erro", width: 265 },
  { key: "in_flight", label: "Em andamento", width: 140, type: "boolean" },
  {
    key: "environment_enabled",
    label: "Ambiente habilitado",
    width: 175,
    type: "boolean",
  },
  { key: "discoveryFrom", label: "Janela de descoberta", width: 175 },
  {
    key: "schemaCount",
    label: "Schemas selecionados",
    width: 175,
    type: "number",
  },
  {
    key: "ownershipEnabled",
    label: "Responsabilidade",
    width: 150,
    type: "boolean",
  },
  { key: "actions", label: "Ações", width: 200, type: "actions" },
];
export const DEFAULT_COLLECTION_COLUMNS = [
  "domain",
  "provider_id",
  "environment_name",
  "enabled",
  "last_status",
  "last_requested_at",
  "last_processed",
  "actions",
];
export const COLUMN_PREFERENCE_KEY = "driftlens.collections.columns.v1";

export function restoreCollectionColumns(): string[] {
  try {
    const stored: unknown = JSON.parse(
      localStorage.getItem(COLUMN_PREFERENCE_KEY) ?? "null",
    );
    if (Array.isArray(stored)) {
      const keys = stored.filter(
        (key): key is string =>
          typeof key === "string" &&
          COLLECTION_COLUMNS.some((column) => column.key === key),
      );
      if (keys.some((key) => key !== "actions"))
        return [...new Set([...keys, "actions"])];
    }
  } catch {
    /* Use defaults when browser storage is unavailable or invalid. */
  }
  return [...DEFAULT_COLLECTION_COLUMNS];
}
