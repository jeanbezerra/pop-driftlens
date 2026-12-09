# Credenciais de provedores

No portal, abra **Administração → Segurança → Credenciais de provedores**. Cadastre nome, provedor, tipo, token e validade opcional. O ambiente seleciona uma credencial salva; a conexão Kubernetes seleciona uma credencial Dynatrace do tipo Platform. O token não volta ao navegador após o cadastro.

Tipos disponíveis: Dynatrace API clássica e Platform, Datadog API key e Application key, New Relic User API key. Cadastrar um tipo não habilita automaticamente um coletor: a coleta continua limitada às capacidades implementadas de cada provedor. Tokens clássicos Dynatrace (`dt0c01`) não autenticam na Query API/Grail.

## Armazenamento e chave

`V6__encrypted_provider_credentials.sql` cria `provider_credential`. O valor é cifrado no backend com AES-256-GCM, nonce aleatório de 96 bits por gravação e tag de 128 bits. Tenant, ID, provedor e tipo entram nos dados autenticados: mover o conteúdo cifrado entre registros invalida a autenticação. Nome, tipo, validade e datas são metadados pesquisáveis. O banco guarda ciphertext, nonce e identificador da chave; a chave não fica no banco.

Em `dev`, na primeira execução com tabela vazia, o serviço gera `AUTH_DIRECTORY/credential-master.key`, ignorado pelo Git. Guarde uma cópia protegida dessa chave **separada do backup do banco**. Perder a chave impede recuperar os tokens. O serviço não gera outra chave se já houver credenciais no banco.

Em `hml`/`prd`, forneça a mesma chave a todas as réplicas por `CREDENTIAL_ENCRYPTION_KEY` (Base64 de 32 bytes aleatórios) ou `CREDENTIAL_ENCRYPTION_KEY_FILE` (arquivo contendo esse Base64). Não use senha humana como chave. O manifesto Kubernetes exige `CREDENTIAL_ENCRYPTION_KEY` no Secret `driftlens-runtime`. O Compose mantém a chave no volume `security-data`. A chave deve permanecer estável entre reinicializações. Uma chave diferente da usada nos registros existentes interrompe a inicialização, em vez de iniciar com tokens inutilizáveis. A substituição da chave mestra exige uma migração de recifragem, ainda fora do escopo; substituir um token de provedor já está disponível na tela.

Esse desenho segue o uso de criptografia autenticada e separação de chaves descrito pelo [OWASP](https://cheatsheetseries.owasp.org/cheatsheets/Cryptographic_Storage_Cheat_Sheet.html) e usa a implementação [JCE do Java 25](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/javax/crypto/Cipher.html).

## Operação e acesso

- Editar sem preencher um novo token preserva o valor cifrado atual. Informar um novo token o substitui e mantém os vínculos dos ambientes.
- Desabilitar ou vencer uma credencial impede seu uso nas próximas requisições ao provedor. Uma requisição já enviada pode terminar.
- Os endpoints `GET/POST /api/v1/credentials` e `PUT /api/v1/credentials/{id}` exigem `ENVIRONMENT_MANAGE`, isolam o tenant e nunca revelam tokens, nonce ou ciphertext. O GET tem busca por nome, filtros e paginação por cursor.
- `PUT /api/v1/environments/{id}/credential` troca o vínculo clássico. A conexão Kubernetes usa `credentialId` em `PUT /api/v1/kubernetes/environments/{id}/connection`.
- Gravações e alterações de vínculos geram auditoria administrativa sem o segredo. A UI usa campo password e limpa o valor ao salvar, fechar ou destruir a tela.
- Na inicialização, referências antigas `env:`/`file:` resolvíveis são importadas e o vínculo passa a `db:UUID`. Referências indisponíveis permanecem para compatibilidade; um administrador pode substituí-las no portal. O valor antigo no ambiente/arquivo não é apagado automaticamente.

Use HTTPS no acesso ao portal/API em ambientes compartilhados. Criptografia no banco protege o conteúdo em repouso; o processo autorizado precisa decifrá-lo em memória para autenticar no provedor. Não existe endpoint de revelação.
