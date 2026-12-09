# Performance

Ensaio executado em PostgreSQL **18.6** isolado no Windows 11, Java **25.0.4**, lotes de **200**, 40.000 entidades com payload sintético de aproximadamente 5 KB, pseudoaleatório determinístico. Consulta e resultados em [performance-results.json](performance-results.json) e [performance-query-plan.json](performance-query-plan.json).

O ensaio executa primeira coleta, outra integral sem alterações e uma terceira com 800 mudanças (2%). A asserção exige exatamente **40.800 versões**. O cenário mede o writer local e persistência; não inclui paginação HTTP, raw storage, staging, processamento do backlog de assessments ou deployment distribuído. Os números são medições locais, não um SLA.

A referência de 120 ciclos/dia e 365 dias do roadmap **não foi validada**. Antes de produção medir retenção anual, TOAST, WAL, índices GiST, autovacuum, backups, restore, múltiplos tenants, relacionamentos e concorrência de longa duração. A avaliação assíncrona e sua vazão precisam de ensaio específico. Não há particionamento até preservar a garantia global contra sobreposições e justificar pelo plano/carga.

Reprodução: defina JDBC_TEST_* para banco dedicado e PERFORMANCE_TEST=true; execute `mvn -Pintegration-tests '-Dit.test=TemporalPlatformTest#benchmarkFortyThousandEntities' verify`. Não apontar para banco compartilhado de aplicação. O JSON registra milissegundos por ciclo. O plano usa EXPLAIN ANALYZE/BUFFERS/WAL de uma página de inventário; capture também planos de comparação e scorecards com a distribuição real antes de ajustar índices.
