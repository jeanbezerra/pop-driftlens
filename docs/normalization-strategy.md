# Normalização

Jackson 3 faz leitura com limites configurados de tamanho/profundidade. Propriedades são ordenadas, números usam representação decimal sem zeros finais e campos voláteis confirmados são removidos. Nulo explícito permanece distinto de propriedade ausente. Apenas conjuntos conhecidos são ordenados por padrão; regras, condições e arrays desconhecidos preservam ordem.

Políticas imutáveis por tenant/domínio permitem inclusão/exclusão por JSON Pointer, normalização de timestamps com offset para UTC em caminhos explícitos e ordenação de arrays explicitamente declarados como conjuntos. A última política criada é usada por lote; sua versão integra `normalizer_version`. Políticas não autorizam manter segredos. Mudança de versão/schema marca o evento como técnico, avaliado UNKNOWN.

O saneamento remove chaves de credenciais, tokens, senhas, URLs de destinos, webhooks e headers; também mascara padrões de token e URL em strings. Settings consulta o schema e remove qualquer propriedade marcada `secret`, inclusive quando seu nome não é conhecido. Sem acesso ao schema, falha antes de gravar raw/staging. Isso limita deliberadamente a coleta no playground fornecido.

Tags, zonas e relacionamentos saem do payload do host/serviço e são versionados separadamente. Identidade de tag efetiva usa SHA-256 do contexto/chave/valor canônicos; nome de equipe nunca é chave primária. O hash é calculado sobre conteúdo normalizado UTF-8, não sobre o payload bruto.
