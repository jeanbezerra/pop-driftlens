"""Read-only capability probe. Never prints credentials or provider payloads."""
import concurrent.futures
import datetime
import json
import pathlib
import urllib.request
import urllib.error

root = pathlib.Path(__file__).resolve().parents[1]
settings = dict(line.split('=', 1) for line in (root / 'services/pop-driftlens-svc/.env').read_text().splitlines() if line and not line.startswith('#'))
base = settings['DYNATRACE_BASE_URL'].rstrip('/')
operations = {
    'HOST': '/api/v2/entities?entitySelector=type(HOST)&pageSize=1&fields=%2Bproperties,%2Btags,%2BmanagementZones,%2BfromRelationships,%2BtoRelationships',
    'SERVICE': '/api/v2/entities?entitySelector=type(SERVICE)&pageSize=1&fields=%2Bproperties,%2Btags,%2BmanagementZones,%2BfromRelationships,%2BtoRelationships',
    'ACTIVE_GATE_CONFIGURATION': '/api/v2/activeGates',
    'SCHEMAS': '/api/v2/settings/schemas?pageSize=1',
}
for domain, schema in [('MANAGEMENT_ZONE','builtin:management-zones'),('TAG','builtin:tags.auto-tagging'),('OWNERSHIP','builtin:ownership.teams'),('SLO_CONFIGURATION','builtin:monitoring.slo'),('ALERTING_POLICY','builtin:alerting.profile'),('NOTIFICATIONS','builtin:problem.notifications')]:
    operations[domain] = '/api/v2/settings/objects?schemaIds=' + schema + '&pageSize=1&fields=objectId,schemaId,schemaVersion,scope,value,modified'
    operations['SCHEMA_' + domain] = '/api/v2/settings/schemas/' + schema

def probe(item):
    domain, path = item
    request = urllib.request.Request(base + path, headers={'Authorization': 'Api-Token ' + settings['DYNATRACE_API_TOKEN'], 'Accept': 'application/json'})
    try:
        with urllib.request.urlopen(request, timeout=25) as response:
            content = json.load(response)
            arrays = {k: len(v) for k, v in content.items() if isinstance(v, list)}
            return {'domain': domain, 'status': response.status, 'responseFields': sorted(content), 'sampleArraySizes': arrays}
    except urllib.error.HTTPError as error:
        return {'domain': domain, 'status': error.code}
    except Exception as error:
        return {'domain': domain, 'status': 'NETWORK_ERROR', 'errorType': type(error).__name__}

with concurrent.futures.ThreadPoolExecutor(max_workers=3) as pool:
    results = list(pool.map(probe, operations.items()))
report = {'checkedAt': datetime.datetime.now(datetime.timezone.utc).isoformat(), 'origin': base, 'results': results}
(root / 'docs/playground-validation.json').write_text(json.dumps(report, indent=2) + '\n')
for result in results:
    print(result['domain'], result['status'])
