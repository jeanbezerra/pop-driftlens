"""Generate the checked-in static OpenAPI contract; no runtime scanner dependency."""
import json
import pathlib
import re

root = pathlib.Path(__file__).resolve().parents[1]
domains = ['HOST','SERVICE','MONITORING_CONFIGURATION','MANAGEMENT_ZONE','TAG','OWNERSHIP','SLO_CONFIGURATION','ACTIVE_GATE_CONFIGURATION','ALERTING_POLICY','KUBERNETES']
schemas = {
    'Problem': {'type':'object','properties':{'type':{'type':'string'},'title':{'type':'string'},'status':{'type':'integer'},'detail':{'type':'string'}}},
    'Page': {'type':'object','required':['items'],'properties':{'items':{'type':'array','items':{'type':'object'}},'nextCursor':{'type':['string','null'],'format':'uuid'}}},
    'Collection': {'type':'object','required':['environmentId','domain','config','intervalSeconds'],'properties':{'environmentId':{'type':'string','format':'uuid'},'domain':{'type':'string','enum':domains},'config':{'type':'object','description':'For KUBERNETES, use KubernetesCollectionConfig with clusterUid and a relative lookbackSeconds window.'},'intervalSeconds':{'type':'integer','minimum':60,'maximum':86400},'enabled':{'type':'boolean'}}},
    'Environment': {'type':'object','required':['id','tenantName','name','baseUrl','credentialId'],'properties':{'id':{'type':'string','format':'uuid'},'tenantName':{'type':'string'},'name':{'type':'string'},'baseUrl':{'type':'string','format':'uri'},'credentialId':{'type':'string','format':'uuid'},'secretRef':{'type':'string','deprecated':True,'writeOnly':True,'description':'Legacy migration compatibility only'}}},
    'Rule': {'type':'object','required':['name','definition'],'properties':{'name':{'type':'string'},'definition':{'type':'object','required':['path','operator','classification','criticality'],'properties':{'path':{'type':'string'},'operator':{'enum':['EQUALS','ADDED','REMOVED','VERSION_DOWNGRADE']},'classification':{'enum':['IMPROVEMENT','REGRESSION','NEUTRAL','UNKNOWN']},'criticality':{'enum':['INFORMATIONAL','LOW','MEDIUM','HIGH','CRITICAL']},'before':{},'after':{},'domain':{'enum':domains},'environmentId':{'type':'string','format':'uuid'}}}}},
    'Policy': {'type':'object','required':['version'],'properties':{'version':{'type':'string'},**{key:{'type':'array','items':{'type':'string'}} for key in ['included','excluded','timestampPaths','unorderedPaths']}}},
    'Sync': {'type':'object','required':['mode'],'properties':{'mode':{'enum':['FULL_SYNC','RECONCILIATION']}}},
    'Confirmation': {'type':'object','required':['reason'],'properties':{'reason':{'type':'string','minLength':1,'maxLength':500}}},
    'Login': {'type':'object','required':['tenantId','username','password'],'properties':{'tenantId':{'type':'string','format':'uuid'},'username':{'type':'string','maxLength':100},'password':{'type':'string','format':'password','maxLength':72,'writeOnly':True}}},
    'Setup': {'type':'object','required':['setupToken','tenantName','username','password'],'properties':{'setupToken':{'type':'string','writeOnly':True},'tenantName':{'type':'string','maxLength':100},'username':{'type':'string','maxLength':100},'password':{'type':'string','format':'password','minLength':12,'maxLength':72,'writeOnly':True}}},
    'CreateUser': {'type':'object','required':['username','password','roles','environments'],'properties':{'username':{'type':'string','pattern':'^[a-zA-Z0-9][a-zA-Z0-9._@-]{2,99}$'},'password':{'type':'string','format':'password','minLength':12,'maxLength':72,'writeOnly':True},'roles':{'type':'array','minItems':1,'maxItems':3,'uniqueItems':True,'items':{'enum':['READER','OPERATOR','ADMIN']}},'environments':{'type':'array','maxItems':200,'uniqueItems':True,'items':{'type':'string','format':'uuid'}}}},
    'UpdateUser': {'type':'object','required':['enabled','roles','environments'],'properties':{'enabled':{'type':'boolean'},'roles':{'type':'array','minItems':1,'maxItems':3,'uniqueItems':True,'items':{'enum':['READER','OPERATOR','ADMIN']}},'environments':{'type':'array','maxItems':200,'uniqueItems':True,'items':{'type':'string','format':'uuid'}}}},
    'ChangePassword': {'type':'object','required':['currentPassword','newPassword'],'properties':{'currentPassword':{'type':'string','format':'password','maxLength':72,'writeOnly':True},'newPassword':{'type':'string','format':'password','minLength':12,'maxLength':72,'writeOnly':True}}},
    'Token': {'type':'object','required':['accessToken','tokenType','expiresIn','tenantId'],'properties':{'accessToken':{'type':'string'},'tokenType':{'const':'Bearer'},'expiresIn':{'type':'integer'},'tenantId':{'type':'string','format':'uuid'}}},
    'User': {'type':'object','properties':{'id':{'type':'string','format':'uuid'},'tenantId':{'type':'string','format':'uuid'},'username':{'type':'string'},'enabled':{'type':'boolean'},'roles':{'type':'array','items':{'type':'string'}},'permissions':{'type':'array','items':{'type':'string'}},'environments':{'type':'array','items':{'type':'string','format':'uuid'}}}},
}
# Kubernetes snapshots are bounded, immutable and queried without external reads.
def ref(name): return {'$ref':'#/components/schemas/'+name}
def array_of(name): return {'type':'array','items':ref(name)}
schemas.update({
 'CredentialSelection':{'type':'object','required':['credentialId'],'properties':{'credentialId':{'type':'string','format':'uuid'}}},
 'CredentialRequest':{'type':'object','required':['name','provider','kind','enabled'],'properties':{'name':{'type':'string','minLength':1,'maxLength':100},'provider':{'enum':['DYNATRACE','DATADOG','NEW_RELIC']},'kind':{'enum':['API_TOKEN','PLATFORM_TOKEN','API_KEY','APPLICATION_KEY','USER_API_KEY']},'secret':{'type':['string','null'],'format':'password','writeOnly':True,'minLength':10,'maxLength':16384,'description':'Required on creation; null/blank on update preserves the saved token'},'enabled':{'type':'boolean'},'expiresAt':{'type':['string','null'],'format':'date-time'}}},
 'CredentialMetadata':{'type':'object','properties':{**{k:{'type':'string'} for k in ['name','provider_id','kind']},'id':{'type':'string','format':'uuid'},'enabled':{'type':'boolean'},'expires_at':{'type':['string','null'],'format':'date-time'},'created_at':{'type':'string','format':'date-time'},'updated_at':{'type':'string','format':'date-time'}}},
 'CredentialPage':{'type':'object','properties':{'items':array_of('CredentialMetadata'),'nextCursor':{'type':['string','null'],'format':'uuid'}}},
 'KubernetesCollectionConfig': {'type':'object','additionalProperties':False,'required':['clusterUid'],'properties':{
   'clusterUid':{'type':'string','pattern':'^[a-zA-Z0-9._:-]{1,200}$'},
   'namespaces':{'type':'array','maxItems':20,'uniqueItems':True,'items':{'type':'string','pattern':'^[a-z0-9][a-z0-9-]{0,62}$'}},
   'lookbackSeconds':{'type':'integer','minimum':300,'maximum':86400,'default':1800},
   'events':{'type':'boolean','default':True},'stability':{'type':'boolean','default':True}},
   'description':'Settings for domain KUBERNETES in the standard collection API. Quartz and manual FULL_SYNC submissions freeze a fresh absolute scope from this relative window. Absolute from/to are not collector settings.'},
 'KubernetesScope': {'type':'object','required':['environmentId','clusterUid','from','to'],'properties':{
   'environmentId':{'type':'string','format':'uuid'},'clusterUid':{'type':'string','pattern':'^[a-zA-Z0-9._:-]{1,200}$'},
   'namespaces':{'type':'array','maxItems':20,'uniqueItems':True,'items':{'type':'string','pattern':'^[a-z0-9][a-z0-9-]{0,62}$'}},
   'from':{'type':'string','format':'date-time'},'to':{'type':'string','format':'date-time'},'events':{'type':'boolean','default':False},'stability':{'type':'boolean','default':False}},
   'description':'One discovered cluster. Window between 5 minutes and 24 hours, not in the future. Scope is immutable per execution.'},
 'KubernetesCapabilities':{'type':'object','properties':{
   'configured':{'type':'boolean'},'prepared':{'type':'boolean','description':'Saved environment credential is usable. Classic cluster discovery uses the Environment API; an explicitly saved Platform connection uses its prepared catalog.'},
   'source':{'type':'string','enum':['CLASSIC','PLATFORM']},
   'platformUrl':{'type':'string'},'credentialId':{'type':'string','description':'Saved credential ID, or empty for a legacy/unconfigured connection. No secret value.'},
   'credentialName':{'type':'string'},'catalog':{'type':'object'},'scanLimitGbytes':{'type':'number'},'maxQueries':{'type':'integer'},'maxHours':{'type':'integer'}}},
 'KubernetesConnection':{'type':'object','required':['platformUrl','credentialId'],'properties':{'platformUrl':{'type':'string','format':'uri'},'credentialId':{'type':'string','format':'uuid','description':'Saved DYNATRACE / PLATFORM_TOKEN credential'}}},
 'KubernetesCoverage':{'type':'object','properties':{'source':{'type':'string'},'status':{'enum':['COMPLETE','PARTIAL','EMPTY','UNAVAILABLE','SKIPPED']},'code':{'type':'string'},'records':{'type':'integer'},'scannedBytes':{'type':'integer','description':'-1 if not reported by the provider'}}},
 'KubernetesTrack':{'type':'object','properties':{'resource':{'type':'string'},'namespace':{'type':'string'},'from':{'type':'string','format':'date-time'},'intervalMillis':{'type':'integer'},'states':{'type':'array','items':{'enum':['HEALTHY','ATTENTION','DEGRADED','CRITICAL','INCONCLUSIVE']}}}},
 'KubernetesHealth':{'type':'object','properties':{'state':{'type':'string'},'coverage':{'type':'string'},'policyVersion':{'type':'string'},'message':{'type':'string'},'affectedWorkloads':{'type':'integer'},'totalWorkloads':{'type':'integer'},'observationState':{'type':'string'},'reasons':{'type':'array','items':{'type':'string'}},'tracks':array_of('KubernetesTrack')}},
 'KubernetesMetric':{'type':'object','properties':{**{k:{'type':'string'} for k in ['key','label','unit','namespace','workload','kind','node','condition','conditionStatus','phase']},'from':{'type':'string','format':'date-time'},'intervalMillis':{'type':'integer'},'values':{'type':'array','items':{'type':['number','null']}}}},
 'KubernetesEvent':{'type':'object','properties':{**{k:{'type':'string'} for k in ['id','objectUid','kind','resource','namespace','workloadKind','workload','reason','message','type','timeBasis','origin']},'firstSeen':{'type':'string','format':'date-time'},'lastSeen':{'type':'string','format':'date-time'},'occurrences':{'type':'integer'},'countKnown':{'type':'boolean'}}},
 'KubernetesResource':{'type':'object','properties':{**{k:{'type':'string'} for k in ['id','uid','kind','name','namespace','parentUid','workloadKind','workload','node','phase','state']},'desired':{'type':['integer','null']},'ready':{'type':['integer','null']},'reasons':{'type':'array','items':{'type':'string'}},'observedAt':{'type':'string','format':'date-time'}}},
 'KubernetesAnalysis':{'type':'object','properties':{'id':{'type':'string','format':'uuid'},'environment_id':{'type':'string','format':'uuid'},'status':{'type':'string'},'scope':ref('KubernetesScope'),'health':ref('KubernetesHealth'),'coverage':array_of('KubernetesCoverage'),'metrics':array_of('KubernetesMetric'),'events':array_of('KubernetesEvent'),'observedAt':{'type':'string','format':'date-time'}}},
 'KubernetesAccepted':{'type':'object','required':['executionId'],'properties':{'executionId':{'type':'string','format':'uuid'}}},
})
for name,item in [('KubernetesEventPage','KubernetesEvent'),('KubernetesResourcePage','KubernetesResource')]:
 schemas[name]={'type':'object','properties':{'items':array_of(item),'nextCursor':{'type':'integer','minimum':0,'description':'Immutable array cursor; zero means no next page'}}}

tags = {
    'Autenticação': 'Configuração inicial, login, sessão, logout e senha.',
    'Usuários e papéis': 'Administração dos usuários, papéis e acessos do tenant.',
    'Credenciais de provedores': 'Cadastro criptografado e metadados dos tokens; nenhuma operação revela o valor salvo.',
    'Provedores e ambientes': 'Catálogo de provedores e cadastro dos ambientes autorizados.',
    'Inventário': 'Consulta de entidades e domínios de coleta.',
    'Histórico e alterações': 'Versões, estados históricos, comparações e alterações das entidades.',
    'Relacionamentos': 'Consulta da topologia entre entidades em um instante.',
    'Coletas': 'Configuração das coletas e solicitação de sincronização.',
    'Execuções de coleta': 'Progresso, repetição e cancelamento das execuções.',
    'Avaliações': 'Resultados, regressões, melhorias e reprocessamento das avaliações.',
    'Regras de avaliação': 'Cadastro e versionamento das regras de avaliação.',
    'Normalização': 'Políticas de normalização dos dados por domínio.',
    'Indicadores': 'Definições, séries históricas e scorecards dos indicadores.',
    'Kubernetes — conexão': 'Conexão Platform e descoberta explícita de capacidades e clusters.',
    'Kubernetes — análises': 'Resultados dos coletores Kubernetes e acompanhamento de snapshots.',
    'Kubernetes — saúde': 'Saúde explicável e métricas temporais salvas.',
    'Kubernetes — evidências': 'Inventário e eventos associados, com filtros e paginação.',
    'Documentação': 'Contrato OpenAPI da versão corrente da API.',
}
doc = {'openapi':'3.1.0','info':{'title':'DriftLens API','version':'1.0.0','description':'API v1, versioned by URL at /api/v1. Breaking changes require a new major URL version. JWT tenant/environment isolation. Times are observations, not inferred source change times.'},'servers':[{'url':'/pop-driftlens-svc'}],'tags':[{'name':name,'description':description} for name,description in tags.items()],'security':[{'bearer':[]}],'components':{'securitySchemes':{'bearer':{'type':'http','scheme':'bearer','bearerFormat':'JWT'}},'schemas':schemas},'paths':{}}

def query(name, kind='string', required=False, **extra):
    return {'name':name,'in':'query','required':required,'schema':{'type':kind,**extra}}

pagination = [query('cursor',format='uuid'),query('limit','integer',minimum=1,maximum=500,default=100)]
filters = [query('environment',format='uuid'),query('provider'),query('domain',enum=domains),query('externalId'),query('ownership'),query('tag'),query('criticality')]

def add(path,method,summary,*,tag,params=None,body=None,status=200,page=False,public=False,response=None):
    if tag not in tags:
        raise ValueError('Unknown OpenAPI category: '+tag)
    parameters = [{'name':name,'in':'path','required':True,'schema':{'type':'integer','minimum':1} if name=='version' else {'type':'string','enum':domains} if name=='domain' else {'type':'string'}} for name in re.findall(r'{(.*?)}',path)] + (params or [])
    responses = {str(status):{'description':'Accepted; follow Location for execution status' if status==202 else 'Success'}}
    if status != 204:
        responses[str(status)]['content']={'application/json':{'schema':{'$ref':'#/components/schemas/Page'} if page else {}}}
        if response:
            responses[str(status)]['content']['application/json']['schema']={'$ref':'#/components/schemas/'+response}
    for error in [400,401,403,404,409,413,429,500]:
        responses[str(error)]={'description':'Problem response','content':{'application/problem+json':{'schema':{'$ref':'#/components/schemas/Problem'}}}}
    operation = {'operationId':method+'_'+re.sub('[^a-zA-Z0-9]+','_',path).strip('_'),'tags':[tag],'summary':summary,'parameters':parameters,'responses':responses}
    if public:
        operation['security']=[]
    if body:
        operation['requestBody']={'required':body!='Sync','content':{'application/json':{'schema':{'$ref':'#/components/schemas/'+body}}}}
    doc['paths'].setdefault('/api/v1'+path,{})[method]=operation

add('/auth/setup','post','Create the first administrator with the local setup code (local mode)',body='Setup',status=201,public=True,response='Token',tag='Autenticação')
add('/auth/login','post','Authenticate with tenant, username and password (local mode)',body='Login',public=True,response='Token',tag='Autenticação')
add('/auth/me','get','Read current database-backed identity (local mode)',response='User',tag='Autenticação')
add('/auth/logout','post','Revoke all current user tokens (local mode)',status=204,tag='Autenticação')
add('/auth/password','put','Change password and revoke tokens (local mode)',body='ChangePassword',status=204,tag='Autenticação')
add('/auth/users','get','List up to 200 tenant users (SECURITY_MANAGE, local mode)',tag='Usuários e papéis')
add('/auth/users','post','Create tenant user with role and environment grants (SECURITY_MANAGE, local mode)',body='CreateUser',status=201,response='User',tag='Usuários e papéis')
add('/auth/users/{id}','put','Update access, preserving the last administrator (SECURITY_MANAGE, local mode)',body='UpdateUser',response='User',tag='Usuários e papéis')
add('/auth/roles','get','List migration-managed roles and permissions (SECURITY_MANAGE, local mode)',tag='Usuários e papéis')
add('/providers','get','List provider catalog',tag='Provedores e ambientes')
add('/environments','get','List authorized environments with kubernetes_ready for prepared configuration selection',tag='Provedores e ambientes')
add('/environments','post','Register environment (ADMIN)',body='Environment',status=201,tag='Provedores e ambientes')
add('/environments/{id}/credential','put','Bind a saved classic credential to the environment (ENVIRONMENT_MANAGE)',body='CredentialSelection',status=204,tag='Provedores e ambientes')
add('/credentials','get','List tenant credential metadata (ENVIRONMENT_MANAGE)',params=[query('provider'),query('kind'),query('search',maxLength=100),query('cursor',format='uuid'),query('limit','integer',minimum=1,maximum=100,default=100)],response='CredentialPage',tag='Credenciais de provedores')
add('/credentials','post','Store an encrypted provider token (ENVIRONMENT_MANAGE)',body='CredentialRequest',status=201,tag='Credenciais de provedores')
add('/credentials/{id}','put','Update metadata or replace the encrypted token (ENVIRONMENT_MANAGE)',body='CredentialRequest',tag='Credenciais de provedores')
add('/entities','get','List observed inventory',params=pagination+filters+[query('at',format='date-time')],page=True,tag='Inventário')
add('/entities/{id}','get','Read current entity',tag='Inventário')
add('/domains','get','List supported collection domains',tag='Inventário')
add('/domains/{domain}/entities','get','List domain inventory',params=pagination+[p for p in filters if p['name']!='domain']+[query('at',format='date-time')],page=True,tag='Inventário')
add('/entities/{id}/versions','get','Read version history',params=[query('afterVersion','integer',minimum=0,default=0),query('limit','integer',minimum=1,maximum=500,default=100)],tag='Histórico e alterações')
add('/entities/{id}/versions/{version}','get','Read numbered version',tag='Histórico e alterações')
add('/entities/{id}/state','get','Read state in half-open validity interval',params=[query('at',required=True,format='date-time')],tag='Histórico e alterações')
add('/entities/{id}/relationships','get','Read topology at an observation time',params=pagination+[query('at',format='date-time')],page=True,tag='Relacionamentos')
add('/entities/{id}/compare','get','Compare a complete pair of versions OR a complete pair of dates',params=[query('fromVersion','integer'),query('toVersion','integer'),query('fromDate',format='date-time'),query('toDate',format='date-time')],tag='Histórico e alterações')
add('/domains/{domain}/compare','get','Compare domain states',params=pagination+[query('from',required=True,format='date-time'),query('to',required=True,format='date-time')],page=True,tag='Histórico e alterações')
for path in ['/changes','/entities/{id}/changes','/entities/{id}/timeline']:
    add(path,'get','List changes (UUID keyset order)',params=pagination+filters+[query('from',format='date-time'),query('to',format='date-time'),query('operation')],page=True,tag='Histórico e alterações')
add('/changes/{id}','get','Read patch and relationship contexts',tag='Histórico e alterações')
add('/entities/{id}/deletion-confirmations','post','Confirm logical deletion after missing tolerance (ADMIN)',body='Confirmation',status=204,tag='Histórico e alterações')
add('/collections','get','Search collections with scheduling and latest execution details',params=pagination+[query('environment',format='uuid'),query('provider'),query('domain',enum=domains),query('enabled','boolean'),query('search',maxLength=120),query('lastStatus',enum=['PENDING','QUEUED','RUNNING','COMPLETED','PARTIALLY_COMPLETED','FAILED','CANCELLED','NEVER_RUN'])],page=True,tag='Coletas')
add('/collections','post','Create collection',body='Collection',status=201,tag='Coletas')
add('/collections/{id}','get','Read authorized collection',tag='Coletas')
add('/collections/{id}','put','Update idle collection',body='Collection',tag='Coletas')
add('/collections/{id}/sync','post','Queue synchronization',body='Sync',status=202,tag='Coletas')
add('/collections/executions','get','List executions',params=pagination,page=True,tag='Execuções de coleta')
add('/collections/executions/{id}','get','Read execution progress',tag='Execuções de coleta')
for action in ['retry','cancel']:
    add('/collections/executions/{id}/'+action,'post',action.capitalize()+' execution',status=202,tag='Execuções de coleta')
for path in ['/assessments','/regressions','/improvements']:
    add(path,'get','List historical assessments',params=pagination+([query('classification')] if path=='/assessments' else []),page=True,tag='Avaliações')
add('/assessments/reprocess','post','Queue historical reassessment page (ADMIN)',params=[query('after',format='uuid'),query('limit','integer',minimum=1,maximum=1000,default=100)],status=202,tag='Avaliações')
add('/assessment-rules','get','List rules',params=pagination,page=True,tag='Regras de avaliação')
add('/assessment-rules','post','Create versioned rule (ADMIN)',body='Rule',status=201,tag='Regras de avaliação')
add('/assessment-rules/{id}','put','Append rule version (ADMIN)',body='Rule',tag='Regras de avaliação')
add('/assessment-rules/{id}/versions','get','List immutable rule versions',params=pagination,page=True,tag='Regras de avaliação')
add('/normalization-policies/{domain}','get','Read normalization policies',tag='Normalização')
add('/normalization-policies/{domain}','post','Create immutable normalization policy (ADMIN)',body='Policy',status=201,tag='Normalização')
add('/indicators','get','Read indicator formulas and units',tag='Indicadores')
add('/indicators/{id}/history','get','Read bounded historical indicator series',params=[query('environment',format='uuid'),query('from',required=True,format='date-time'),query('to',required=True,format='date-time'),query('limit','integer',minimum=1,maximum=500,default=100)],tag='Indicadores')
add('/scorecards','get','Read latest known indicators at date',params=[query('at',format='date-time')],tag='Indicadores')
add('/openapi','get','Read this OpenAPI contract',tag='Documentação')
add('/kubernetes/environments/{id}/capabilities','get','Reuse the saved environment credential and list clusters through the Environment API, or read an explicitly prepared Platform connection',response='KubernetesCapabilities',tag='Kubernetes — conexão')
add('/kubernetes/environments/{id}/connection','put','Configure allowed Platform origin and saved Platform credential (ENVIRONMENT_MANAGE)',body='KubernetesConnection',status=204,tag='Kubernetes — conexão')
add('/kubernetes/environments/{id}/discover','post','Explicitly discover clusters, metrics and event access with bounded queries',tag='Kubernetes — conexão')
add('/kubernetes/environments/{id}/namespaces','post','Explicitly query namespaces of one cluster',params=[query('clusterUid',required=True)],tag='Kubernetes — conexão')
add('/kubernetes/analyses','get','List authorized analyses with immutable scopes and health',params=[query('environment',format='uuid'),query('cursor',format='uuid'),query('limit','integer',minimum=1,maximum=100,default=25)],page=True,tag='Kubernetes — análises')
add('/kubernetes/analyses/{id}','get','Read execution and saved evidence without querying the provider',response='KubernetesAnalysis',tag='Kubernetes — análises')
add('/kubernetes/analyses/{id}/cancel','post','Cancel queued or running analysis',status=202,tag='Kubernetes — análises')
add('/kubernetes/analyses/{id}/health','get','Read versioned health assessment and timeline',response='KubernetesHealth',tag='Kubernetes — saúde')
add('/kubernetes/analyses/{id}/metrics','get','Read bounded metric series with missing samples preserved',tag='Kubernetes — saúde')
for path,response in [('inventory','KubernetesResourcePage'),('events','KubernetesEventPage')]:
 add('/kubernetes/analyses/{id}/'+path,'get','Search saved '+path+' evidence',params=[query('namespace',maxLength=63),query('search',maxLength=120),query('kind',maxLength=50),query('resource',maxLength=253),query('cursor','integer',minimum=0,default=0),query('limit','integer',minimum=1,maximum=100,default=25)],response=response,tag='Kubernetes — evidências')

doc['paths']['/api/v1/openapi']['get']['security']=[]

content=json.dumps(doc,indent=2,ensure_ascii=False)+'\n'
(root/'services/pop-driftlens-svc/src/main/resources/openapi.json').write_text(content,encoding='utf-8')
