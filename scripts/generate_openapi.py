"""Generate the checked-in static OpenAPI contract; no runtime scanner dependency."""
import json
import pathlib
import re

root = pathlib.Path(__file__).resolve().parents[1]
domains = ['HOST','SERVICE','MONITORING_CONFIGURATION','MANAGEMENT_ZONE','TAG','OWNERSHIP','SLO_CONFIGURATION','ACTIVE_GATE_CONFIGURATION','ALERTING_POLICY']
schemas = {
    'Problem': {'type':'object','properties':{'type':{'type':'string'},'title':{'type':'string'},'status':{'type':'integer'},'detail':{'type':'string'}}},
    'Page': {'type':'object','required':['items'],'properties':{'items':{'type':'array','items':{'type':'object'}},'nextCursor':{'type':['string','null'],'format':'uuid'}}},
    'Collection': {'type':'object','required':['environmentId','domain','config','intervalSeconds'],'properties':{'environmentId':{'type':'string','format':'uuid'},'domain':{'type':'string','enum':domains},'config':{'type':'object'},'intervalSeconds':{'type':'integer','minimum':60,'maximum':86400},'enabled':{'type':'boolean'}}},
    'Environment': {'type':'object','required':['id','tenantName','name','baseUrl','secretRef'],'properties':{'id':{'type':'string','format':'uuid'},'tenantName':{'type':'string'},'name':{'type':'string'},'baseUrl':{'type':'string','format':'uri'},'secretRef':{'type':'string','pattern':'^(env:|file:).+'}}},
    'Rule': {'type':'object','required':['name','definition'],'properties':{'name':{'type':'string'},'definition':{'type':'object','required':['path','operator','classification','criticality'],'properties':{'path':{'type':'string'},'operator':{'enum':['EQUALS','ADDED','REMOVED','VERSION_DOWNGRADE']},'classification':{'enum':['IMPROVEMENT','REGRESSION','NEUTRAL','UNKNOWN']},'criticality':{'enum':['INFORMATIONAL','LOW','MEDIUM','HIGH','CRITICAL']},'before':{},'after':{},'domain':{'enum':domains},'environmentId':{'type':'string','format':'uuid'}}}}},
    'Policy': {'type':'object','required':['version'],'properties':{'version':{'type':'string'},**{key:{'type':'array','items':{'type':'string'}} for key in ['included','excluded','timestampPaths','unorderedPaths']}}},
    'Sync': {'type':'object','required':['mode'],'properties':{'mode':{'enum':['FULL_SYNC','RECONCILIATION']}}},
    'Confirmation': {'type':'object','required':['reason'],'properties':{'reason':{'type':'string','minLength':1,'maxLength':500}}},
}
doc = {'openapi':'3.1.0','info':{'title':'DriftLens API','version':'0.0.1','description':'JWT tenant/environment isolation. Times are observations, not inferred source change times.'},'servers':[{'url':'/api/v1'}],'security':[{'bearer':[]}],'components':{'securitySchemes':{'bearer':{'type':'http','scheme':'bearer','bearerFormat':'JWT'}},'schemas':schemas},'paths':{}}

def query(name, kind='string', required=False, **extra):
    return {'name':name,'in':'query','required':required,'schema':{'type':kind,**extra}}

pagination = [query('cursor',format='uuid'),query('limit','integer',minimum=1,maximum=500,default=100)]
filters = [query('environment',format='uuid'),query('provider'),query('domain',enum=domains),query('externalId'),query('ownership'),query('tag'),query('criticality')]

def add(path,method,summary,*,params=None,body=None,status=200,page=False):
    parameters = [{'name':name,'in':'path','required':True,'schema':{'type':'integer','minimum':1} if name=='version' else {'type':'string','enum':domains} if name=='domain' else {'type':'string'}} for name in re.findall(r'{(.*?)}',path)] + (params or [])
    responses = {str(status):{'description':'Accepted; follow Location for execution status' if status==202 else 'Success'}}
    if status != 204:
        responses[str(status)]['content']={'application/json':{'schema':{'$ref':'#/components/schemas/Page'} if page else {}}}
    for error in [400,401,403,404,409,413,429,500]:
        responses[str(error)]={'description':'Problem response','content':{'application/problem+json':{'schema':{'$ref':'#/components/schemas/Problem'}}}}
    operation = {'operationId':method+'_'+re.sub('[^a-zA-Z0-9]+','_',path).strip('_'),'summary':summary,'parameters':parameters,'responses':responses}
    if body:
        operation['requestBody']={'required':body!='Sync','content':{'application/json':{'schema':{'$ref':'#/components/schemas/'+body}}}}
    doc['paths'].setdefault(path,{})[method]=operation

add('/providers','get','List provider catalog')
add('/environments','get','List authorized environments')
add('/environments','post','Register environment (ADMIN)',body='Environment',status=201)
add('/entities','get','List observed inventory',params=pagination+filters+[query('at',format='date-time')],page=True)
add('/entities/{id}','get','Read current entity')
add('/domains','get','List supported collection domains')
add('/domains/{domain}/entities','get','List domain inventory',params=pagination+[p for p in filters if p['name']!='domain']+[query('at',format='date-time')],page=True)
add('/entities/{id}/versions','get','Read version history',params=[query('afterVersion','integer',minimum=0,default=0),query('limit','integer',minimum=1,maximum=500,default=100)])
add('/entities/{id}/versions/{version}','get','Read numbered version')
add('/entities/{id}/state','get','Read state in half-open validity interval',params=[query('at',required=True,format='date-time')])
add('/entities/{id}/relationships','get','Read topology at an observation time',params=pagination+[query('at',format='date-time')],page=True)
add('/entities/{id}/compare','get','Compare a complete pair of versions OR a complete pair of dates',params=[query('fromVersion','integer'),query('toVersion','integer'),query('fromDate',format='date-time'),query('toDate',format='date-time')])
add('/domains/{domain}/compare','get','Compare domain states',params=pagination+[query('from',required=True,format='date-time'),query('to',required=True,format='date-time')],page=True)
for path in ['/changes','/entities/{id}/changes','/entities/{id}/timeline']:
    add(path,'get','List changes (UUID keyset order)',params=pagination+filters+[query('from',format='date-time'),query('to',format='date-time'),query('operation')],page=True)
add('/changes/{id}','get','Read patch and relationship contexts')
add('/entities/{id}/deletion-confirmations','post','Confirm logical deletion after missing tolerance (ADMIN)',body='Confirmation',status=204)
add('/collections','get','List collection definitions',params=pagination,page=True)
add('/collections','post','Create collection',body='Collection',status=201)
add('/collections/{id}','get','Read authorized collection')
add('/collections/{id}','put','Update idle collection',body='Collection')
add('/collections/{id}/sync','post','Queue synchronization',body='Sync',status=202)
add('/collections/executions','get','List executions',params=pagination,page=True)
add('/collections/executions/{id}','get','Read execution progress')
for action in ['retry','cancel']:
    add('/collections/executions/{id}/'+action,'post',action.capitalize()+' execution',status=202)
for path in ['/assessments','/regressions','/improvements']:
    add(path,'get','List historical assessments',params=pagination+([query('classification')] if path=='/assessments' else []),page=True)
add('/assessments/reprocess','post','Queue historical reassessment page (ADMIN)',params=[query('after',format='uuid'),query('limit','integer',minimum=1,maximum=1000,default=100)],status=202)
add('/assessment-rules','get','List rules',params=pagination,page=True)
add('/assessment-rules','post','Create versioned rule (ADMIN)',body='Rule',status=201)
add('/assessment-rules/{id}','put','Append rule version (ADMIN)',body='Rule')
add('/assessment-rules/{id}/versions','get','List immutable rule versions',params=pagination,page=True)
add('/normalization-policies/{domain}','get','Read normalization policies')
add('/normalization-policies/{domain}','post','Create immutable normalization policy (ADMIN)',body='Policy',status=201)
add('/indicators','get','Read indicator formulas and units')
add('/indicators/{id}/history','get','Read bounded historical indicator series',params=[query('environment',format='uuid'),query('from',required=True,format='date-time'),query('to',required=True,format='date-time'),query('limit','integer',minimum=1,maximum=500,default=100)])
add('/scorecards','get','Read latest known indicators at date',params=[query('at',format='date-time')])
add('/openapi','get','Read this OpenAPI contract')

content=json.dumps(doc,indent=2,ensure_ascii=False)+'\n'
(root/'services/pop-driftlens-svc/src/main/resources/openapi.json').write_text(content,encoding='utf-8')
