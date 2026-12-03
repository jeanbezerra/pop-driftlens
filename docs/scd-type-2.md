# SCD Type 2

Primeira observação cria identidade, versão 1 e evento CREATED. Mesmo hash com mesmo schema e normalizador atualiza apenas a observação. Conteúdo diferente fecha a versão atual e abre outra em uma única transação, junto com UPDATED, patch, atributos e outbox. A exclusão lógica produz uma versão tombstone; retorno da mesma identidade produz REACTIVATED.

Vigência é semiaberta: a versão anterior não atende exatamente `valid_to`, e a seguinte atende exatamente `valid_from`. `valid_to IS NULL` identifica a versão vigente. `collected_at` e `valid_from` se referem à observação atribuída pela plataforma; `source_modified_at` só é preenchido quando a origem o fornece.

O motor compara a última observação, não apenas o início da versão vigente. Por isso uma coleta atrasada não pode sobrescrever um estado confirmado posteriormente, mesmo se uma coleta recente não tiver criado versão. No mesmo timestamp, conteúdo idêntico é idempotente e conteúdo diferente é rejeitado.

Locks na identidade cobrem também a primeira inserção. A transação fecha versões antes de inserir novas; índices parciais e exclusão GiST constituem a defesa final contra duplicidade/sobreposição. Falha em relacionamentos ou eventos desfaz a versão do lote inteiro.

MISSING é estado operacional, com evento próprio, sem tombstone automático. Somente uma coleta completa e promovida pode reconciliar o escopo. A confirmação administrativa de exclusão exige contador e tolerância configuráveis; registra auditoria e não transforma ausência em prova de exclusão na origem. Backfill anterior ao estado conhecido não usa esse caminho e atualmente é rejeitado.
