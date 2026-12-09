import { parseJson, Row } from "../../core/models";

export interface ConfigurationField {
  key: string;
  label: string;
  type: "text" | "boolean" | "string-list" | "integer";
  required: boolean;
  defaultValue: unknown;
  description: string;
}
export interface CollectionCapability {
  domain: string;
  configurationFields: ConfigurationField[];
  syncModes: string[];
  minIntervalSeconds: number;
  maxIntervalSeconds: number;
}
export interface CollectionProvider {
  id: string;
  name: string;
  collectionSupported: boolean;
  collectionCapabilities: CollectionCapability[];
}
export type ConfigurationValues = Record<string, string | boolean>;

export function splitConfiguration(
  capability: CollectionCapability | undefined,
  config: Row,
): { values: ConfigurationValues; advanced: Row } {
  const values: ConfigurationValues = {};
  const advanced = { ...config };
  for (const field of capability?.configurationFields ?? []) {
    const value = config[field.key] ?? field.defaultValue;
    values[field.key] =
      field.type === "string-list"
        ? Array.isArray(value)
          ? value.join("\n")
          : ""
        : field.type === "boolean"
          ? value === true
          : String(value ?? "");
    delete advanced[field.key];
  }
  return { values, advanced };
}

export function buildConfiguration(
  capability: CollectionCapability,
  values: ConfigurationValues,
  advanced: string,
  original?: Row,
): Row {
  const result = parseJson(advanced);
  for (const field of capability.configurationFields) {
    const value = values[field.key];
    if (
      original &&
      !(field.key in original) &&
      !field.required &&
      value === field.defaultValue
    ) {
      delete result[field.key];
      continue;
    }
    if (field.type === "boolean") {
      result[field.key] = value === true;
      continue;
    }
    const content = String(value ?? "").trim();
    if (!content && field.required)
      throw new Error("Preencha o campo: " + field.label + ".");
    if (!content) {
      delete result[field.key];
      continue;
    }
    if (field.type === "integer") {
      const number = Number(content);
      if (!Number.isSafeInteger(number)) throw new Error(field.label + ": informe um número inteiro.");
      result[field.key] = number;
    } else if (field.type === "string-list") {
      const items = [
        ...new Set(
          content
            .split("\n")
            .map((item) => item.trim())
            .filter(Boolean),
        ),
      ];
      if (
        items.length > 50 ||
        items.some((item) => !/^[a-zA-Z0-9:._-]{1,200}$/.test(item))
      )
        throw new Error(
          "Informe até 50 schemas válidos, um identificador por linha.",
        );
      result[field.key] = items;
    } else {
      if (content.length > 512)
        throw new Error(field.label + ": use até 512 caracteres.");
      result[field.key] = content;
    }
  }
  if (capability.domain === "KUBERNETES") {
    if (!/^[a-zA-Z0-9._:-]{1,200}$/.test(String(result['clusterUid'] ?? '')))
      throw new Error("Selecione um cluster Kubernetes.");
    const seconds = Number(result['lookbackSeconds'] ?? 1800);
    if (!Number.isInteger(seconds) || seconds < 300 || seconds > 86400)
      throw new Error("A janela móvel deve ficar entre 300 e 86400 segundos.");
    const namespaces = result['namespaces'] as string[] | undefined;
    if (namespaces && (namespaces.length > 20 || namespaces.some(n => !/^[a-z0-9][a-z0-9-]{0,62}$/.test(n))))
      throw new Error("Escolha até 20 namespaces válidos.");
  }
  return result;
}
