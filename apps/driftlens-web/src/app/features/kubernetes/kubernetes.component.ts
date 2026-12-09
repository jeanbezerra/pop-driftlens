import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';

import { DatePipe } from '@angular/common';

import { FormsModule } from '@angular/forms';

import { ActivatedRoute, Router, RouterLink } from '@angular/router';

import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { Subscription, switchMap, take, takeWhile, timer } from 'rxjs';

import { ApiService, errorMessage } from '../../core/api.service';

import { CatalogService } from '../../core/catalog.service';

import { SessionService } from '../../core/session.service';

import { Page, Row, object, text } from '../../core/models';

import { StatusComponent, ButtonComponent, InputComponent, LoadingComponent, ModalComponent, NoticeComponent } from '../../shared/ui';

import { ProviderComponent } from '../../shared/provider.component';

import { IconComponent } from '../../shared/icon.component';

import { KubernetesChartComponent } from './kubernetes-chart.component';

import { ChartMode } from './kubernetes-charts';

import { HEALTH_LABELS, SOURCE_LABELS, KubernetesAnalysis, KubernetesEvent, KubernetesPage, KubernetesResource, activeAnalysis } from './kubernetes.models';

interface EvidenceColumn { key: string; label: string; }

const EVENT_COLUMNS: EvidenceColumn[] = [{key:'lastSeen',label:'Última ocorrência / observação'},{key:'firstSeen',label:'Primeira ocorrência'},{key:'type',label:'Tipo'},{key:'reason',label:'Motivo'},{key:'kind',label:'Tipo de recurso'},{key:'resource',label:'Recurso'},{key:'namespace',label:'Namespace'},{key:'workload',label:'Workload'},{key:'occurrences',label:'Ocorrências'},{key:'timeBasis',label:'Base do horário'},{key:'origin',label:'Origem'}];

const RESOURCE_COLUMNS: EvidenceColumn[] = [{key:'name',label:'Recurso'},{key:'kind',label:'Tipo de recurso'},{key:'namespace',label:'Namespace'},{key:'workload',label:'Workload'},{key:'node',label:'Node'},{key:'state',label:'Estado observado'},{key:'desired',label:'Réplicas desejadas'},{key:'ready',label:'Réplicas prontas'},{key:'phase',label:'Fase'},{key:'uid',label:'UID'},{key:'parentUid',label:'UID proprietário'}];

@Component({ standalone:true, selector:'dl-kubernetes', imports:[FormsModule,DatePipe,RouterLink,StatusComponent,ButtonComponent,InputComponent,LoadingComponent,ModalComponent,NoticeComponent,ProviderComponent,IconComponent,KubernetesChartComponent],

  templateUrl:'./kubernetes.component.html', styleUrl:'./kubernetes.component.css', changeDetection:ChangeDetectionStrategy.OnPush })

export class KubernetesComponent implements OnInit {

  private readonly api=inject(ApiService); public readonly catalog=inject(CatalogService); public readonly session=inject(SessionService);

  private readonly route=inject(ActivatedRoute); private readonly router=inject(Router); private readonly destroy=inject(DestroyRef);

  public readonly labels=HEALTH_LABELS; public readonly sourceLabels=SOURCE_LABELS; public readonly active=activeAnalysis;

  public readonly environments=computed(()=>this.catalog.environments().filter(e=>e['provider_id']==='DYNATRACE'&&e['enabled']!==false));



  public readonly rows=signal<Row[]>([]);public readonly nextHistory=signal<string|null>(null);public readonly historyLoading=signal(false);

  public readonly analysis=signal<KubernetesAnalysis|null>(null);public readonly detail=signal<Row|null>(null);

  public readonly error=signal('');public readonly notice=signal('');public readonly evidenceLoading=signal(false);

  public readonly columnsEditor=signal(false);

  public readonly events=signal<KubernetesEvent[]>([]);public readonly resources=signal<KubernetesResource[]>([]);public readonly nextEvidence=signal(0);

  public readonly evidencePage=signal(1);public readonly visibleKeys=signal<string[]>([]);

  public readonly mode=signal<ChartMode>('health'); public evidenceType:'events'|'inventory'='events';

  public listEnvironment=''; public namespace='';public workload='';public workloadSearch='';public search='';public kind=''; public limit=25;


  private historyCursors:(string|undefined)[]=[undefined]; public historyPage=1;

  private evidenceCursors:number[]=[0];private applied={namespace:'',resource:'',search:'',kind:''};

  private polling?:Subscription;private detailRequest=0;private evidenceRequest=0;private historyRequest=0;

  public readonly columns=computed(()=>this.evidenceTypeSignal()==='events'?EVENT_COLUMNS:RESOURCE_COLUMNS);

  private readonly evidenceTypeSignal=signal<'events'|'inventory'>('events');

  public readonly visibleColumns=computed(()=>this.columns().filter(c=>this.visibleKeys().includes(c.key)));

  public workloadChoices():string[] {
    if(!this.namespace)return [];
    const a=this.analysis();const search=this.workloadSearch.trim().toLocaleLowerCase();
    return [...new Set([...(a?.health?.tracks??[]).filter(t=>t.namespace===this.namespace).map(t=>t.resource),...(a?.metrics??[]).filter(m=>m.namespace===this.namespace&&m.workload).map(m=>m.kind.toLowerCase()+'/'+m.workload)])].filter(name=>!search||name.toLocaleLowerCase().includes(search)).sort();
  }

  public namespaceFilters():string[]{const a=this.analysis();return [...new Set([...(a?.health?.tracks??[]).map(t=>t.namespace),...(a?.metrics??[]).map(m=>m.namespace),...(a?.events??[]).map(e=>e.namespace),...(a?.scope.namespaces??[])].filter(Boolean))].sort();}

  public readonly views:{id:ChartMode;label:string}[]=[{id:'health',label:'Saúde'},{id:'events',label:'Eventos'},{id:'availability',label:'Disponibilidade'},{id:'stability',label:'Estabilidade'}];

  public relatedNamespace():void {this.namespace=String(this.detail()?.['namespace']??'');this.workload='';this.detail.set(null);this.applyFilters();}

  public relatedWorkload():void {this.namespace=String(this.detail()?.['namespace']??'');this.workload=String(this.detail()?.['workloadKind']??'')+'/'+String(this.detail()?.['workload']??'');this.detail.set(null);this.kind='';this.applyFilters();}

  public ngOnInit():void {

    this.catalog.refresh();this.restoreColumns();

    this.route.queryParamMap.pipe(takeUntilDestroyed(this.destroy)).subscribe(params=>{

      this.listEnvironment=params.get('environment')??'';this.filterHistory();

      const id=params.get('analysis');if(id)this.loadAnalysis(id);else{this.polling?.unsubscribe();this.detailRequest++;this.evidenceRequest++;this.analysis.set(null);}

    });

    this.destroy.onDestroy(()=>this.polling?.unsubscribe());

  }

  public label(value:string):string{return this.labels[value]??value;}

  public value(row:Row,key:string):string {return text(row,key,'—');}

  public cluster(row:Row):string{return String(object(row['scope'])['clusterUid']??'—');}

  public environmentName(id:string):string{return this.catalog.environmentName(id);}

  public loadHistory(cursor=this.historyCursors.at(-1)):void {

    const sequence=++this.historyRequest;this.historyLoading.set(true);this.error.set('');

    this.api.get<Page>('/kubernetes/analyses',{environment:this.listEnvironment,cursor,limit:25}).pipe(takeUntilDestroyed(this.destroy)).subscribe({next:p=>{if(sequence!==this.historyRequest)return;this.rows.set(p.items);this.nextHistory.set(p.nextCursor??null);this.historyLoading.set(false);},error:e=>{if(sequence!==this.historyRequest)return;this.historyLoading.set(false);this.error.set(errorMessage(e));}});

  }

  public filterHistory():void {this.historyCursors=[undefined];this.historyPage=1;this.loadHistory();}

  public historyNext():void {const cursor=this.nextHistory();if(cursor){this.historyCursors.push(cursor);this.historyPage++;this.loadHistory(cursor);}}

  public historyPrevious():void {if(this.historyPage>1){this.historyCursors.pop();this.historyPage--;this.loadHistory(this.historyCursors.at(-1));}}

  public open(id:string):void {void this.router.navigate([], {relativeTo:this.route,queryParams:{analysis:id},queryParamsHandling:'merge'});}

  public close():void {void this.router.navigate([], {relativeTo:this.route,queryParams:{analysis:null},queryParamsHandling:'merge'});}

  public refresh():void {const id=this.analysis()?.id;if(id)this.loadAnalysis(id);}

  private loadAnalysis(id:string):void {

    this.polling?.unsubscribe();const request=++this.detailRequest;this.error.set('');this.notice.set('');this.analysis.set(null);this.events.set([]);this.resources.set([]);this.namespace='';this.workload='';this.workloadSearch='';this.search='';this.kind='';

    // Poll only this queued execution, for at most three minutes. Completed snapshots cause no polling.

    this.polling=timer(0,1500).pipe(take(120),switchMap(()=>this.api.get<KubernetesAnalysis>(`/kubernetes/analyses/${id}`)),takeWhile(a=>activeAnalysis(a.status),true),takeUntilDestroyed(this.destroy)).subscribe({next:a=>{if(request!==this.detailRequest)return;this.analysis.set(a);if(!activeAnalysis(a.status)){this.applyFilters();this.loadHistory(this.historyCursors.at(-1));}},error:e=>this.error.set(errorMessage(e)),complete:()=>{if(this.analysis()&&activeAnalysis(this.analysis()!.status))this.notice.set('A execução continua no serviço. Use Atualizar para consultar o resultado.');}});

  }

  public cancel():void {const a=this.analysis();if(!a||!this.session.can('COLLECTION_WRITE')||!activeAnalysis(a.status))return;this.api.post(`/kubernetes/analyses/${a.id}/cancel`).pipe(takeUntilDestroyed(this.destroy)).subscribe({next:()=>this.refresh(),error:e=>this.error.set(errorMessage(e))});}

  public setMode(mode:ChartMode):void {this.mode.set(mode);if(mode==='events'&&this.evidenceType!=='events')this.changeEvidence('events');}

  public changeEvidence(type:'events'|'inventory'):void {this.evidenceType=type;this.evidenceTypeSignal.set(type);this.kind='';this.restoreColumns();this.applyFilters();}

  public applyFilters():void {this.applied={namespace:this.namespace,resource:this.workload,search:this.search.trim(),kind:this.kind};this.evidenceCursors=[0];this.evidencePage.set(1);this.fetchEvidence(0);}

  public fetchEvidence(cursor:number):void {

    const a=this.analysis();if(!a?.health)return;this.evidenceLoading.set(true);const component=this.evidenceType;const request=this.detailRequest;const evidenceRequest=++this.evidenceRequest;

    this.api.get<KubernetesPage<KubernetesEvent|KubernetesResource>>(`/kubernetes/analyses/${a.id}/${component}`,{...this.applied,cursor,limit:this.limit}).pipe(takeUntilDestroyed(this.destroy)).subscribe({next:p=>{if(request!==this.detailRequest||component!==this.evidenceType||evidenceRequest!==this.evidenceRequest)return;if(component==='events')this.events.set(p.items as KubernetesEvent[]);else this.resources.set(p.items as KubernetesResource[]);this.nextEvidence.set(p.nextCursor);this.evidenceLoading.set(false);},error:e=>{if(evidenceRequest!==this.evidenceRequest)return;this.evidenceLoading.set(false);this.error.set(errorMessage(e));}});

  }

  public next():void {const cursor=this.nextEvidence();if(cursor){this.evidenceCursors.push(cursor);this.evidencePage.update(p=>p+1);this.fetchEvidence(cursor);}}

  public previous():void {if(this.evidencePage()>1){this.evidenceCursors.pop();this.evidencePage.update(p=>p-1);this.fetchEvidence(this.evidenceCursors.at(-1)??0);}}

  public cell(row:object,key:string):string {const r=row as Row;const value=r[key];if(value==null||value==='')return '—';if(['firstSeen','lastSeen','observedAt'].includes(key))return new Date(String(value)).toLocaleString('pt-BR');if(key==='state')return this.label(String(value));if(key==='timeBasis')return value==='SOURCE_EVENT_TIME'?'Horário do evento':'Observação no Dynatrace';if(key==='occurrences'&&r['countKnown']===false)return `${value} (agregado)`;return String(value);}

  public inspect(row:object):void {this.detail.set({...row});}

  public inspectEvent(id:string):void {const e=this.analysis()?.events?.find(e=>e.id===id);if(e)this.inspect(e);}

  public detailEntries():[string,unknown][] {return Object.entries(this.detail()??{});}

  public toggleColumn(key:string):void {const values=this.visibleKeys();if(values.includes(key)){if(values.length>1)this.visibleKeys.set(values.filter(k=>k!==key));}else this.visibleKeys.set([...values,key]);try{localStorage.setItem('driftlens.kubernetes.columns.'+this.evidenceType,JSON.stringify(this.visibleKeys()));}catch{}}

  private restoreColumns():void {const defaults=this.evidenceType==='events'?['lastSeen','type','reason','resource','namespace','workload','occurrences']:['name','kind','namespace','node','state','desired','ready'];let keys=defaults;try{const value:unknown=JSON.parse(localStorage.getItem('driftlens.kubernetes.columns.'+this.evidenceType)??'null');if(Array.isArray(value)){const valid=value.filter((v):v is string=>typeof v==='string'&&this.columns().some(c=>c.key===v));if(valid.length)keys=[...new Set(valid)];}}catch{}this.visibleKeys.set(keys);}

}

