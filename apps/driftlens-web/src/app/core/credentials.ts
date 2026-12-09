export interface Credential { id:string; name:string; provider_id:string; kind:string; enabled:boolean; expires_at:string|null; created_at:string; updated_at:string; }
export const CREDENTIAL_KINDS:Record<string,{id:string;label:string}[]>={
 DYNATRACE:[{id:'API_TOKEN',label:'API clássica'},{id:'PLATFORM_TOKEN',label:'Platform / Grail'}],
 DATADOG:[{id:'API_KEY',label:'API key'},{id:'APPLICATION_KEY',label:'Application key'}],
 NEW_RELIC:[{id:'USER_API_KEY',label:'User API key'}],
};
export function usableCredential(c:Credential):boolean{return c.enabled&&(!c.expires_at||Date.parse(c.expires_at)>Date.now());}
