export interface NavigationItem {

  readonly path: string;

  readonly label: string;

  readonly icon: string;

  readonly permission?: string;

}



export interface NavigationTopic {

  readonly id: string;

  readonly label: string;

  readonly icon: string;

  readonly items: readonly NavigationItem[];

}



export interface NavigationArea {

  readonly id: string;

  readonly label: string;

  readonly topics: readonly NavigationTopic[];

}



// Area → topic → resource. Topics without available resources stay hidden.

export const NAVIGATION: readonly NavigationArea[] = [

  {

    id: "explore",

    label: "Explorar",

    topics: [

      {

        id: "overview",

        label: "Panorama",

        icon: "home",

        items: [{ path: "/visao-geral", label: "Visão geral", icon: "home" }],

      },

      { id: "kubernetes", label: "Kubernetes", icon: "globe", items: [{ path: "/kubernetes", label: "Saúde dos clusters", icon: "chart" }] },

      {

        id: "inventory",

        label: "Inventário",

        icon: "database",

        items: [

          { path: "/inventario", label: "Entidades", icon: "database" },

          { path: "/alteracoes", label: "Alterações", icon: "branch" },

        ],

      },

    ],

  },

  {

    id: "operate",

    label: "Operar",

    topics: [

      {

        id: "synchronization",

        label: "Sincronização",

        icon: "sync",

        items: [

          { path: "/coletas", label: "Coletas", icon: "sync" },

          { path: "/execucoes", label: "Execuções", icon: "clock" },

        ],

      },

    ],

  },

  {

    id: "analyze",

    label: "Analisar",

    topics: [

      {

        id: "changes",

        label: "Mudanças",

        icon: "shield",

        items: [

          { path: "/avaliacoes", label: "Avaliações", icon: "shield" },

          { path: "/regras", label: "Regras de avaliação", icon: "document" },

          { path: "/normalizacao", label: "Normalização", icon: "filter" },

        ],

      },

      {

        id: "metrics",

        label: "Indicadores",

        icon: "chart",

        items: [

          {

            path: "/indicadores",

            label: "Scorecards e histórico",

            icon: "chart",

          },

        ],

      },

    ],

  },

  {

    id: "administration",

    label: "Administração",

    topics: [

      {

        id: "general",

        label: "Geral",

        icon: "settings",

        items: [

          { path: "/catalogo", label: "Provedores e ambientes", icon: "globe" },

        ],

      },

      {

        id: "security",

        label: "Segurança",

        icon: "shield",

        items: [

          {

            path: "/credenciais", label: "Credenciais de provedores", icon: "shield", permission: "ENVIRONMENT_MANAGE",
          },
          {
            path: "/usuarios",

            label: "Usuários e papéis",

            icon: "people",

            permission: "SECURITY_MANAGE",

          },

        ],

      },

      { id: "database", label: "Banco de dados", icon: "database", items: [] },

      {

        id: "personalization",

        label: "Personalização",

        icon: "settings",

        items: [],

      },

    ],

  },

];

