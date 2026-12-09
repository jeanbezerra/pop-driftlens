import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, Subject } from 'rxjs';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiService } from '../../core/api.service';
import { SessionService } from '../../core/session.service';
import { KubernetesCollectorSettingsComponent } from './kubernetes-collector-settings.component';
import { KubernetesCapabilities } from '../kubernetes/kubernetes.models';

const capabilities: KubernetesCapabilities = {configured:true, platformUrl:'https://test.apps.dynatrace.com',
  prepared:true, credentialName:'Token cadastrado', catalog:{clusters:[{uid:'cluster',name:'Produção'}]}, scanLimitGbytes:.1, maxHours:24, maxQueries:8};

describe('Kubernetes settings inside the collector', () => {
  let api: {get: ReturnType<typeof vi.fn>; post: ReturnType<typeof vi.fn>; put: ReturnType<typeof vi.fn>};
  beforeEach(() => {
    api = {get:vi.fn(() => of(capabilities)), post:vi.fn(() => of({items:['prod','dev'],partial:false})), put:vi.fn(() => of({}))};
    TestBed.configureTestingModule({imports:[KubernetesCollectorSettingsComponent], providers:[provideRouter([]),{provide:ApiService,useValue:api}]});
    TestBed.inject(SessionService).identity.set({id:'user',tenantId:'tenant',username:'operator',enabled:true,roles:['OPERATOR'],permissions:['API_READ','COLLECTION_WRITE'],environments:['env']});
  });
  function fixture() {
    const f = TestBed.createComponent(KubernetesCollectorSettingsComponent);
    f.componentRef.setInput('environmentId','env');
    f.componentRef.setInput('values',{clusterUid:'cluster',namespaces:'prod',lookbackSeconds:'1800',events:true,stability:false});
    f.detectChanges();
    return f;
  }
  it('restores saved cluster, namespaces, window and sources without external discovery', async () => {
    const f=fixture(); await f.whenStable();
    expect(api.get).toHaveBeenCalledWith('/kubernetes/environments/env/capabilities');
    expect(api.post).not.toHaveBeenCalled();
    expect((f.nativeElement as HTMLElement).textContent).toContain('Token cadastrado');
    expect(f.nativeElement.querySelector('dl-credential-picker')).toBeNull();
    expect((f.nativeElement as HTMLElement).textContent).not.toContain('Configurar conexão');
    expect((f.nativeElement.querySelector('select') as HTMLSelectElement).value).toBe('cluster');
    expect((f.nativeElement.querySelector('input[type=number]') as HTMLInputElement).value).toBe('1800');
  });
  it('uses only saved capabilities and never configures or discovers from the collector', async () => {
    const f=fixture(); await f.whenStable();
    expect(api.get).toHaveBeenCalledExactlyOnceWith('/kubernetes/environments/env/capabilities');
    expect(api.post).not.toHaveBeenCalled();expect(api.put).not.toHaveBeenCalled();
    expect((f.nativeElement as HTMLElement).textContent).not.toContain('Verificar acesso');
  });
  it('selects the only prepared cluster automatically without modifying saved credentials', () => {
    const f=TestBed.createComponent(KubernetesCollectorSettingsComponent);
    f.componentRef.setInput('environmentId','env');f.componentRef.setInput('values',{clusterUid:'',namespaces:'',lookbackSeconds:'1800'});
    const changed=vi.fn();f.componentInstance.valuesChange.subscribe(changed);f.detectChanges();
    expect(changed).toHaveBeenCalledWith(expect.objectContaining({clusterUid:'cluster'}));expect(api.put).not.toHaveBeenCalled();
  });
  it('directs incomplete configurations to environment management without an embedded connection form', async () => {
    api.get.mockReturnValueOnce(of({...capabilities,prepared:false}));
    const f=fixture();await f.whenStable();
    expect((f.nativeElement as HTMLElement).textContent).toContain('Preparar configuração em Provedores e ambientes');
    expect(f.nativeElement.querySelector('select')).toBeNull();expect(f.nativeElement.querySelector('dl-credential-picker')).toBeNull();
    expect(api.post).not.toHaveBeenCalled();expect(api.put).not.toHaveBeenCalled();
  });
  it('clears namespaces when the operator selects a different cluster', () => {
    const c=fixture().componentInstance;
    const changed=vi.fn();c.valuesChange.subscribe(changed);
    c.selectCluster('another');
    expect(changed).toHaveBeenCalledWith(expect.objectContaining({clusterUid:'another',namespaces:'',lookbackSeconds:'1800'}));
  });
  it('ignores stale capability responses after switching environments', () => {
    const first = new Subject<KubernetesCapabilities>();
    api.get.mockReturnValueOnce(first);
    const f=fixture();
    f.componentRef.setInput('environmentId','second');f.detectChanges();
    first.next({...capabilities,platformUrl:'https://old.apps.dynatrace.com'});
    expect(f.componentInstance.capabilities()?.platformUrl).toBe(capabilities.platformUrl);
  });
  it('blocks discovery and edits in read-only mode', async () => {
    const f=fixture(); f.componentRef.setInput('disabled',true); f.detectChanges(); await f.whenStable();
    const c=f.componentInstance, changed=vi.fn(); c.valuesChange.subscribe(changed);
    c.selectCluster('other'); c.update('events',false);
    expect(api.post).not.toHaveBeenCalled();expect(changed).not.toHaveBeenCalled();
    expect((f.nativeElement.querySelector('select') as HTMLSelectElement).disabled).toBe(true);
  });
});
