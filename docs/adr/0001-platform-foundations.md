# 0001 — Fundação temporal e operacional

Status: aceito. Java 25 / Spring Boot 4.1.3 existentes, MVC e Spring Data JDBC; SQL nativo com JdbcClient/JdbcTemplate. Jackson 3 conforme [Boot 4.1](https://docs.spring.io/spring-boot/4.1/reference/features/json.html). Resilience4j core 2.3.0 sem starter Spring Boot 3: integração programática evita acoplamento a autoconfiguração incompatível. Quartz, Flyway e Testcontainers usam versões do BOM do Boot; verificar resolução Maven e testes.

Tracing utiliza `spring-boot-starter-opentelemetry` gerenciado pelo Boot 4.1, conforme [documentação de tracing](https://docs.spring.io/spring-boot/4.1/reference/actuator/tracing.html). O cliente JDK injeta explicitamente os headers de propagação; criar um HttpClient diretamente não instala a instrumentação dos builders Spring.

1. SCD2 preserva snapshots completos; `[valid_from, valid_to)` representa observação, não instante real da mudança.
2. PostgreSQL/JSONB + btree_gist garantem uma versão vigente e intervalos sem sobreposição; nenhum particionamento inicial que enfraqueça essas garantias. Medir antes de particionar.
3. SHA-256 compara somente snapshot canônico com normalizador/schema identificados. Retorno a hash anterior é legítimo. Mudança de normalizador/schema gera evento técnico UNKNOWN.
4. JSON Patch RFC 6902 e atributos analíticos coexistem com snapshots. Arrays ordenados preservam semântica; conjuntos conhecidos são ordenados explicitamente.
5. Relacionamentos têm identidade e vigência próprias; referências externas não exigem inventar payloads de destinos.
6. Reconciliação apenas após todas as páginas e mesma definição de escopo. Ausência gera MISSING; exclusão requer confirmação explícita, tolerância e contador. Inventários de janela nunca sofrem exclusão por ausência.
7. Fila PostgreSQL com leases, Quartz JDBC e workers limitados; promoção de staging por lotes. Falhas parciais não reconciliam. Outbox transacional para avaliação confiável; não promete entrega exactly-once.
8. JWT validado com issuer/audience, RBAC e claims tenant_id/environments. Queries sempre filtram tenant e ambiente. RLS seria defesa adicional, mas precisa role runtime e contexto de conexão corretamente propagado; não habilitar policy inoperante.
9. Raw local saneado com checksum, metadados e retenção. Contrato de armazenamento extensível a S3; credenciais não integram o objeto.
10. Sem AWS obrigatória. Backfill e incremental são rejeitados até existir implementação correta; não mapear silenciosamente para FULL_SYNC.
