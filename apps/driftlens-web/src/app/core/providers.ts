export interface ProviderBrand {
  readonly id: string;
  readonly name: string;
  readonly logo: string;
}

export const DEFAULT_PROVIDERS: readonly ProviderBrand[] = [
  {
    id: "DYNATRACE",
    name: "Dynatrace",
    logo: "assets/providers/dynatrace.svg",
  },
  { id: "DATADOG", name: "Datadog", logo: "assets/providers/datadog.svg" },
  { id: "NEW_RELIC", name: "New Relic", logo: "assets/providers/newrelic.svg" },
];

export function providerBrand(value: unknown): ProviderBrand | undefined {
  const key = String(value ?? "")
    .replace(/[\s_-]/g, "")
    .toUpperCase();
  return DEFAULT_PROVIDERS.find(
    (provider) => provider.id.replace(/_/g, "") === key,
  );
}
