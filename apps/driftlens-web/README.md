# DriftLens Web

Portal Angular 22 com Fluent UI Web Components, integrado à API v1 do serviço Java. O projeto é independente, sem Nx, React ou infraestrutura adicional de observabilidade.

## Executar localmente

Requer Node.js 24.15 ou superior na linha 24 e npm. Na raiz do repositório:

```powershell
cd apps/driftlens-web
npm ci
npm start
```

Abra **http://127.0.0.1:4200**. A API deve estar em execução em `http://127.0.0.1:8080/pop-driftlens-svc`. O proxy em `proxy.conf.json` encaminha `/pop-driftlens-svc/**` para esse endereço, incluindo o Swagger. Se mudar a porta do serviço, ajuste o `target` desse arquivo e reinicie o servidor Angular. Para mudar a porta do portal: `npm start -- --port 14200`.

Entre com tenant, usuário e senha já cadastrados. Se a instalação ainda não tiver usuários, use **Configurar primeiro acesso**, informando o código de `.security/setup-token` do serviço. Após o cadastro, a página Minha conta exibe o tenant criado, que deve ser guardado para os próximos logins. O portal não cria contas ou credenciais automaticamente.

Em instalações com `AUTH_MODE=external`, use **Acessar com token**. O servidor valida o JWT antes de liberar o portal; a administração local de usuários e senhas fica indisponível nesse modo.

O token fica somente na memória da aba. Atualizar a página exige novo login. Respostas 401 encerram a sessão; 403 mostram a falta de permissão. As ações são exibidas conforme as permissões do usuário, e a API continua responsável por autorizar cada requisição.

## Recursos

| Área do portal | Operações disponíveis |
| --- | --- |
| Acesso e minha conta | Setup inicial, login, identidade, logout e troca de senha |
| Usuários e papéis | Listar, criar, habilitar/desabilitar, conceder papéis e ambientes; consultar a matriz de permissões |
| Visão geral | Ambientes, coletas, execuções recentes e alterações obtidos da API |
| Inventário | Consulta global ou por domínio, filtros, consulta temporal e paginação |
| Entidade | Estado atual/histórico, versões, snapshots, relacionamentos, alterações e linha do tempo |
| Comparações | Snapshots por versão ou instante; comparação histórica de um domínio |
| Exclusão lógica | Confirmação com motivo, sujeita às validações do serviço |
| Coletas | Cadastro, edição, configuração JSON e sincronização completa ou reconciliação |
| Execuções | Progresso, completude, dados de erro, repetição e cancelamento cooperativo |
| Provedores e ambientes | Catálogos de provedores/domínios, ambientes autorizados e cadastro de ambiente |
| Avaliações | Todas as classificações, regressões, melhorias, contexto e reprocessamento paginado |
| Regras | Cadastro, edição com nova versão e consulta das versões imutáveis |
| Normalização | Consulta e criação de políticas por domínio, incluindo timestamps e conjuntos sem ordem |
| Indicadores | Definições, fórmulas, scorecards temporais e histórico por ambiente/período |

As contagens da visão geral representam as páginas consultadas e indicam quando há mais registros; não simulam totais globais. Resultados e amostras ausentes têm estados vazios próprios. Definições, patches e configurações variáveis são apresentados em JSON sem interpretação de HTML.

## Operação das coletas

A página Coletas usa pesquisa e paginação no servidor. Os filtros incluem ambiente, provedor, recurso, agendamento e resultado da última execução (incluindo nunca executada). A pesquisa textual procura ambiente, identificador e código do provedor/recurso; até 120 caracteres. As páginas usam cursores por UUID, com Anterior/Próxima e tamanhos de 10, 25, 50 ou 100. Alterar um filtro sem pesquisar não modifica as páginas da consulta aplicada.

A tabela apresenta uma informação por coluna. O botão **Colunas** permite selecionar entre 22 informações, incluindo intervalo, próxima execução programada, horários, modo, itens, páginas, completude e código de erro. Ações ficam sempre disponíveis. A seleção é uma preferência local não sensível, salva na chave `driftlens.collections.columns.v1`. Muitas colunas habilitam rolagem horizontal, preservando larguras legíveis.

O modal segue Provedor → Ambiente → Recurso → Parâmetros → Agendamento. Os recursos e campos vêm de `collectionCapabilities` do endpoint `/api/v1/providers`, derivados dos conectores instalados. Para Dynatrace, Hosts e Serviços oferecem janela de descoberta e ownership; Tags oferece janela; Monitoramento exige schemas explícitos. Demais recursos usam seus escopos fixos. Recursos indisponíveis não permitem cadastro. O backend também valida domínio/provedor e os parâmetros tipados. Campos avançados existentes são preservados ao editar.

Coletas sob demanda são configurações com agendamento desabilitado. A execução manual exige confirmação e usa os modos disponíveis no recurso. Credenciais continuam referenciadas no ambiente. A disponibilidade anunciada pelo catálogo corresponde aos conectores instalados; permissões e disponibilidade das APIs do ambiente ainda são verificadas na execução.

A migration V4 acrescenta índices para paginação e consulta da última execução por coletor. A API não carrega todo o catálogo para filtrar no navegador e não faz contagem global a cada página. A última execução é determinada por horário de solicitação e identificador de desempate; o horário programado não garante início imediato.

## Provedores padrão e logos locais

O catálogo padrão contém **Dynatrace** (`DYNATRACE`), **Datadog** (`DATADOG`) e **New Relic** (`NEW_RELIC`). A migration V3 cadastra esses provedores preservando os ambientes existentes. O endpoint `/api/v1/providers` informa `collectionSupported` conforme os conectores instalados; o catálogo identifica quais já permitem coleta. Atualmente os coletores implementados são do Dynatrace.

Os logos ficam em `public/assets/providers` e são servidos pela própria aplicação, sem chamadas a CDN no navegador. São os SVGs Devicon fornecidos pelo usuário, versão resolvida 2.18.0, com origem, hashes e licença junto aos arquivos. `ProviderComponent` centraliza o uso nas tabelas, no catálogo e nos detalhes; o seletor de provedor do inventário usa o mesmo catálogo de identidades.

Novos coletores e a área de customizações para coletas genéricas serão implementados em escopos próprios. Nenhum conector genérico é habilitado por este cadastro.

## Navegação em três níveis

A configuração em `src/app/layout/navigation.ts` organiza o menu em **área → tópico → recurso**. Exemplos: Administração → Segurança → Usuários e papéis; Explorar → Inventário → Entidades. Os tópicos são expansíveis por teclado, e o tópico da rota ativa abre automaticamente, inclusive ao acessar diretamente uma entidade.

Cada recurso pode exigir uma permissão. Tópicos e áreas sem recursos autorizados ficam ocultos. Banco de dados e Personalização já têm tópicos reservados na configuração; aparecem quando seus recursos forem adicionados. Novos escopos, como snapshots de eventos Kubernetes de diferentes provedores, podem ser adicionados em Explorar com a mesma estrutura. Esses recursos futuros ainda não têm telas ou endpoints implementados.

O login apresenta somente a marca, os campos e as ações de acesso. O tenant continua obrigatório porque identifica a organização na API. A sessão continua em memória: o F5 exige novo login; a persistência da autenticação requer uma alteração específica nesse fluxo.

## Build e testes

```powershell
npm test
npm run build
```

Os 38 testes usam Vitest, jsdom e o backend HTTP de testes do Angular. Cobrem autenticação, cabeçalhos, revogação, erros, filtros, cursores, configuração e operações de recursos, além da integração dos inputs com Angular Forms e renderização segura. Não precisam de Docker, banco de dados ou navegador instalado. O backend real deve ser validado separadamente.

O build produz `dist/driftlens-web/browser`. Publique esses arquivos em um servidor HTTP com fallback das rotas do portal para `index.html` e encaminhe `/pop-driftlens-svc/` para a API na mesma origem. Exemplo de configuração do servidor corporativo:

```nginx
location /pop-driftlens-svc/ {
    proxy_pass http://driftlens-api:8080/pop-driftlens-svc/;
    proxy_set_header Host $host;
    proxy_set_header X-Forwarded-Proto $scheme;
}

location / {
    try_files $uri $uri/ /index.html;
}
```

O proxy do Angular é exclusivo do desenvolvimento. O build não incorpora credenciais, tokens ou a configuração `.env` do backend.

## Implementação e Fluent 2

- Angular standalone, rotas carregadas sob demanda, signals, OnPush e HttpClient; serviços e funcionalidades separados por responsabilidade.
- Componentes oficiais: button, text-input, field, spinner e badge de `@fluentui/web-components` 3.2.5. Wrappers Angular concentram o registro, os eventos e ControlValueAccessor; `CUSTOM_ELEMENTS_SCHEMA` é restrito a esses componentes.
- HTML semântico para formulários, selects, tabelas, navegação e dialogs. Botões e inputs preservam seus controles Fluent oficiais.
- Tema claro oficial de `@fluentui/tokens`; valores de marca próprios para a navegação, ilustrações CSS e cartões. Essas superfícies são personalizadas, alinhadas ao Fluent, e explicam o aviso de cores na auditoria estática.
- Ícones SVG oficiais de `@fluentui/svg-icons`, com os dados de geometria preservados em `shared/icons.ts` e atribuição MIT. Logos de marca dos provedores usam os SVGs locais do Devicon com licença e origem preservadas.
- Layout responsivo, link para pular ao conteúdo, rótulos associados, estados de erro anunciados, dialogs nativos com restauração de foco, suporte a movimento reduzido e cores forçadas.
- Auditoria estática: zero erros; um aviso de cores próprias. Build de produção e 38 testes aprovados. A inspeção visual e de teclado em navegador real ficou pendente por indisponibilidade da captura de navegador nesta sessão; o jsdom não valida a implementação interna dos Web Components.
- Resultado: **CONFORME COM EXCEÇÕES**. Não foi executado axe nem validado contraste de todas as superfícies em navegador real.

## Novos recursos

- **Explorar → Kubernetes → Saúde dos clusters**: análises sob demanda, snapshots, timelines ECharts e evidências filtradas. [Fluxo e limites](../../docs/kubernetes-health.md).
- **Administração → Segurança → Credenciais de provedores**: cadastro e substituição de tokens criptografados; seleção pelo ambiente e pela conexão Platform. [Configuração da chave](../../docs/provider-credentials.md).

## Kubernetes pelo fluxo de coletores

Prepare a conexão Kubernetes uma vez em Provedores e ambientes, selecionando uma credencial já cadastrada. Em Coletas, escolha Kubernetes e uma configuração de ambiente pronta; conexão e token são reutilizados. Um cluster único é selecionado automaticamente; namespaces, fontes e janela móvel ficam em Opções da coleta. Habilitar agenda as execuções pelo Quartz; Executar utiliza a mesma definição e fila. A tela Kubernetes lista os resultados salvos, com as coletas mais recentes primeiro, e não possui formulário de execução independente. Definições antigas permanecem editáveis para configuração, preservando o histórico.
