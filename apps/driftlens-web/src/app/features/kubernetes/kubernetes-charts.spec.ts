import { describe, it, expect } from 'vitest';
import { eventChart, healthChart, metricChart, ChartColors } from './kubernetes-charts';
import { KubernetesHealth, KubernetesScope, KubernetesMetric, KubernetesEvent } from './kubernetes.models';
const scope: KubernetesScope={environmentId:'env',clusterUid:'cluster',namespaces:[],from:'2026-12-01T12:00:00Z',to:'2026-12-01T12:10:00Z',events:true,stability:true};
const colors: ChartColors={text:'black',muted:'gray',grid:'gray',brand:'blue',success:'green',warning:'orange',danger:'red',unknown:'gray',background:'white'};
const health: KubernetesHealth={state:'INCONCLUSIVE',coverage:'PARTIAL',policyVersion:'v1',message:'Sem dados',affectedWorkloads:0,totalWorkloads:1,observationState:'HEALTHY',reasons:[],tracks:[{resource:'cluster',namespace:'',from:scope.from,intervalMillis:60000,states:['HEALTHY','HEALTHY','INCONCLUSIVE','DEGRADED']}]};
describe('Kubernetes evidence charts',()=>{
  it('preserves unknown intervals as separate segments and clips the selected window',()=>{
    const view=healthChart(health,scope,colors);
    expect(view.rows).toHaveLength(3);expect(view.rows.map(r=>r[3])).toContain('Inconclusivo');
    expect(view.rows.map(r=>r[3])).toContain('Degradado');expect(view.description).toContain('não recuperação');
  });
  it('does not invent zero samples or historical desired replicas',()=>{
    const metric:KubernetesMetric={key:'dt.kubernetes.pods',label:'Pods',unit:'pods',namespace:'prod',workload:'api',kind:'deployment',node:'',condition:'Ready',conditionStatus:'',phase:'Running',from:scope.from,intervalMillis:60000,values:[2,null,1]};
    const view=metricChart([metric],scope,'availability',colors);
    expect(view.rows.map(r=>r[2])).toEqual([2,'Sem dados',1]);expect(view.description).toContain('não são projetadas no passado');
  });
  it('filters one namespace without combining same-name workloads from different namespaces',()=>{
    const h={...health,tracks:[...health.tracks,{...health.tracks[0],resource:'api',namespace:'prod'},{...health.tracks[0],resource:'api',namespace:'dev'}]};
    const view=healthChart(h,scope,colors,'prod','api');expect(view.rows.every(r=>String(r[0]).startsWith('prod /'))).toBe(true);
  });
  it('paginates hundreds of tracks and prioritizes affected workloads without omitting later pages',()=>{
    const tracks=Array.from({length:350},(_,i)=>({...health.tracks[0],resource:'deployment/api-'+String(i).padStart(3,'0'),namespace:'prod',states:[i===349?'DEGRADED':'HEALTHY']}));
    const h={...health,tracks:[health.tracks[0],...tracks]};
    const first=healthChart(h,scope,colors);expect(first.totalTracks).toBe(351);expect(first.rows.some(r=>String(r[0]).includes('api-349'))).toBe(true);
    const all=[];for(let offset=0;offset<351;offset+=15)all.push(...healthChart(h,scope,colors,'','',offset).rows.map(r=>String(r[0])));
    expect(new Set(all).size).toBe(351);
    const selected=healthChart(h,scope,colors,'prod','deployment/api-200');expect(selected.totalTracks).toBe(1);expect(selected.rows[0][0]).toContain('api-200');
  });
  it('represents an aggregated event once at the last observation',()=>{
    const event:KubernetesEvent={id:'e',objectUid:'p',kind:'POD',resource:'api-pod',namespace:'prod',workloadKind:'deployment',workload:'api',reason:'BackOff',message:'Error',type:'Warning',firstSeen:scope.from,lastSeen:'2026-12-01T12:05:00Z',occurrences:20,countKnown:false,timeBasis:'DYNATRACE_OBSERVATION_TIME',origin:'KUBERNETES_EVENT'};
    const view=eventChart([event],scope,colors);expect(view.rows).toHaveLength(1);expect(view.rows[0][3]).toBe('Contagem agregada / parcial');expect(view.description).toContain('não representa o instante de cada repetição');
  });
});
