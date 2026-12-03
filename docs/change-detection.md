# Detecção de alterações

O motor compara o hash com a versão corrente e a versão do contrato/normalizador. Retorno a hash anterior produz nova versão legítima. Snapshots completos permitem consultas históricas sem reconstruir uma cadeia de deltas.

Patches seguem RFC 6902: add/remove/replace, JSON Pointer com escapes `~0` e `~1`, recursão em objetos e substituição atômica de arrays. Atributos persistem caminho, operação, valor anterior/atual e categoria STRUCTURAL, TECHNICAL ou RELATIONSHIP.

Eventos de entidade aplicam o patch ao snapshot do payload anterior. Eventos `subject_type=RELATIONSHIP` aplicam o patch a `before_context`, produzindo `after_context`, e não obrigam nova versão do payload da entidade. Os contextos são retornados pelo detalhe da alteração. MISSING carrega patch vazio e indica conhecimento incompleto, não exclusão.

Alterações sem regra de negócio aplicável são NEUTRAL; contratos alterados e ausências são UNKNOWN. Apenas a avaliação semântica pode gerar IMPROVEMENT ou REGRESSION.
