import { Component, input, output, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiService } from '../../core/api.service';
import { CatalogService } from '../../core/catalog.service';
import { SessionService } from '../../core/session.service';
import { KubernetesComponent } from './kubernetes.component';
import { KubernetesChartComponent } from './kubernetes-chart.component';
@Component({selector:'dl-kubernetes-chart',standalone:true,template:''})
class ChartStub {analysis=input<unknown>();mode=input<unknown>();namespace=input<unknown>();workload=input<unknown>();selectedEvent=output<string>();}
describe('Kubernetes collector results',()=>{
  let api:{get:ReturnType<typeof vi.fn>;post:ReturnType<typeof vi.fn>;put:ReturnType<typeof vi.fn>};
  beforeEach(async()=>{
    localStorage.clear();api={get:vi.fn(()=>of({items:[],nextCursor:null})),post:vi.fn(()=>of({executionId:'run'})),put:vi.fn(()=>of({}))};
    TestBed.configureTestingModule({imports:[KubernetesComponent],providers:[provideRouter([]),{provide:ApiService,useValue:api},{provide:CatalogService,useValue:{environments:signal([{id:'env',name:'Produção',provider_id:'DYNATRACE'}]),refresh:vi.fn(),environmentName:()=> 'Produção'}},{provide:ActivatedRoute,useValue:{queryParamMap:of(convertToParamMap({}))}}]})
      .overrideComponent(KubernetesComponent,{remove:{imports:[KubernetesChartComponent]},add:{imports:[ChartStub]}});
    await TestBed.compileComponents();
    TestBed.inject(SessionService).establish('t',{id:'user',tenantId:'tenant',username:'reader',enabled:true,roles:['OPERATOR'],permissions:['API_READ','COLLECTION_WRITE'],environments:['env']},900);
  });
  it('opens saved analyses without querying the provider on initial page load',async()=>{
    const f=TestBed.createComponent(KubernetesComponent);await f.whenStable();expect(api.get).toHaveBeenCalledWith('/kubernetes/analyses',expect.anything());expect(api.post).not.toHaveBeenCalled();
  });
  it('provides navigation to collectors without an analysis submission form', async()=>{
    const f=TestBed.createComponent(KubernetesComponent);await f.whenStable();
    const element = f.nativeElement as HTMLElement;
    expect(element.textContent).toContain('Configurar coletores');
    expect(element.textContent).not.toContain('Nova análise');
    expect(element.querySelector('input[type="datetime-local"]')).toBeNull();
    expect(api.post).not.toHaveBeenCalled();
  });
  it('finds workloads across hundreds of tracks inside the same namespace',()=>{
    const c=TestBed.createComponent(KubernetesComponent).componentInstance;
    c.analysis.set({id:'run',environment_id:'env',status:'COMPLETED',requested_at:'',scope:{environmentId:'env',clusterUid:'cluster',namespaces:[],from:'',to:'',events:true,stability:false},health:{state:'HEALTHY',coverage:'COMPLETE',policyVersion:'v1',message:'',affectedWorkloads:0,totalWorkloads:350,observationState:'HEALTHY',reasons:[],tracks:Array.from({length:350},(_,i)=>({resource:'deployment/api-'+i,namespace:'prod',from:'',intervalMillis:60000,states:[]}))}});
    c.namespace='prod';expect(c.workloadChoices()).toHaveLength(350);c.workloadSearch='api-349';expect(c.workloadChoices()).toEqual(['deployment/api-349']);
  });
  it('column preferences contain only presentation settings and preserve one data column',()=>{
    const c=TestBed.createComponent(KubernetesComponent).componentInstance;c.visibleKeys.set(['reason']);c.toggleColumn('reason');expect(c.visibleKeys()).toEqual(['reason']);c.toggleColumn('resource');expect(JSON.parse(localStorage.getItem('driftlens.kubernetes.columns.events')!)).toEqual(['reason','resource']);expect(api.post).not.toHaveBeenCalled();
  });
});
