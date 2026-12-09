# Revisão de Kubernetes e credenciais — 08/12/2026

## Escopo entregue

| Requisito | Implementação |
| --- | --- |
| Coletor Kubernetes padrão | Ambiente autorizado, cluster descoberto, namespaces, janela móvel e fontes; agendamento Quartz, execução manual pela mesma fila, cancelamento e orçamento de consulta |
| Clusters, namespaces e workloads | Topologia consultada separadamente dos pods; identidade/owner e relações preservadas quando disponíveis |
| Saúde e erros | Readiness por workload, condições dos nodes, reinícios/OOM e eventos; política versionada e motivos explícitos |
| Timelines | Saúde, disponibilidade, estabilidade e eventos em ECharts 6.1.0/TypeScript; tokens Fluent e tabela alternativa |
| Muitos workloads e pods | Até 1.000 workloads avaliados, timeline paginada de 15 faixas, busca por workload, 2.000 séries por fonte; até 5.000 objetos principais e mais 5.000 pods, com truncamento explícito |
| Reabrir resultados | Snapshot imutável no PostgreSQL; listagem retorna resumo sem timelines; consulta de resultados não chama Dynatrace |
| Evidências grandes | Filtros, paginação no backend e seleção de colunas; proteção contra respostas fora de ordem no frontend |
| Tokens no banco | AES-256-GCM com nonce aleatório e contexto autenticado; chave fora do banco e verificação da chave na inicialização |
| Cadastro simples | Administração → Segurança → Credenciais de provedores; nome, provedor, tipo, validade, habilitação e substituição de token |
| Vínculo de credenciais | Ambiente escolhe credencial clássica; Kubernetes escolhe Platform. Migração de referências legadas resolvíveis na inicialização |
| Acesso e documentação | API v1 categorizada em OpenAPI; tenant/ambiente e RBAC; metadados sem segredo; auditoria administrativa sem token |
| Operação | Migrations V5/V6, grants de runtime, chave em volume dev/Secret de produção e documentação operacional |

## Evidências de validação

- 75 testes do backend, incluindo arquitetura, criptografia, chave incorreta/ausente, permissões, normalização e saúde.
- 56 testes do frontend; build de produção concluído.
- 17 testes de integração com PostgreSQL 18 dedicado; migrations e 43 tabelas verificadas. O banco temporário é removido após o ensaio.
- Cenário sintético de integração com **350 workloads em um namespace e 5.001 pods**: diagnóstico preserva a falha do último workload; detalhamento dos pods fica parcial; inventário dos workloads continua paginado.
- ECharts real renderizou as visões de saúde, disponibilidade e eventos em SVG, sem coordenadas inválidas. A paginação de centenas de faixas tem teste TypeScript.
- Auditor Fluent: zero erros e um aviso de cores já existente em `src/styles.css`.
- `restart.cmd -o` gera JAR e JaCoCo HTML e inicia o serviço. As verificações HTTP cobrem health, portal, proxy/OpenAPI e rejeição de acessos anônimos às novas APIs.

## Aceite ainda pendente

**Não considerar todo o roadmap encerrado.** Falta executar as consultas no Grail do cliente com credencial Platform válida e confirmar contratos, permissões, custo e incidentes conhecidos. O token fornecido na conversa era clássico. A inspeção visual manual não foi concluída: o host de acesso ao navegador estava indisponível e a captura da janela nativa expirou em duas tentativas. A carga sintética não substitui um piloto representativo no tenant.

Problemas Dynatrace como fonte, capacidade/CPU/memória, HPA/PVC e comparação de períodos permanecem como expansão. Os limites acima são guardas locais, não uma garantia de cobertura integral para qualquer cardinalidade: limites de séries, bytes ou leitura tornam a cobertura parcial.

Consulte [saúde Kubernetes](kubernetes-health.md), [credenciais e chave](provider-credentials.md) e [roadmap](roadmap-kubernetes-health.md).
