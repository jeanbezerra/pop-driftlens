import { TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { CredentialPickerComponent } from '../../shared/credential-picker.component';
import { provideRouter } from '@angular/router';
import { of, Subject } from 'rxjs';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiService } from '../../core/api.service';
import { SessionService } from '../../core/session.service';
import { KubernetesConnectionComponent } from './kubernetes-connection.component';
import { KubernetesCapabilities } from '../kubernetes/kubernetes.models';

const saved: KubernetesCapabilities={configured:true,prepared:true,platformUrl:'https://test.apps.dynatrace.com',
  credentialId:'saved',credentialName:'Token de produção',catalog:{clusters:[{uid:'cluster',name:'Produção'}]},scanLimitGbytes:.1,maxQueries:8,maxHours:24};

describe('Prepared Kubernetes environment configuration',()=>{
  let api:{get:ReturnType<typeof vi.fn>;put:ReturnType<typeof vi.fn>;post:ReturnType<typeof vi.fn>};
  beforeEach(()=>{
    api={get:vi.fn(path=>of(path==='/credentials'?{items:[{id:'saved',name:'Token de produção',enabled:true}]}:saved)),put:vi.fn(()=>of({})),post:vi.fn(()=>of(saved.catalog))};
    TestBed.configureTestingModule({imports:[KubernetesConnectionComponent],providers:[provideRouter([]),{provide:ApiService,useValue:api}]});
    TestBed.inject(SessionService).identity.set({id:'admin',tenantId:'tenant',username:'admin',roles:['ADMIN'],enabled:true,permissions:['API_READ','ENVIRONMENT_MANAGE','COLLECTION_WRITE'],environments:['env']});
  });
  function fixture(){
    const f=TestBed.createComponent(KubernetesConnectionComponent);f.componentRef.setInput('environmentId','env');
    f.componentRef.setInput('baseUrl','https://test.live.dynatrace.com');f.detectChanges();return f;
  }
  it('restores the saved token reference and URL without asking for the token value',async()=>{
    const f=fixture();await f.whenStable();f.detectChanges();await f.whenStable();
    expect(f.componentInstance.connection).toEqual({platformUrl:saved.platformUrl,credentialId:'saved'});
    const select=f.nativeElement.querySelector('select') as HTMLSelectElement;
    expect(f.debugElement.query(By.directive(CredentialPickerComponent)).componentInstance.value()).toBe('saved');
    expect(select.selectedOptions[0].textContent).toBe('Token de produção');
    expect(f.nativeElement.querySelector('input[type=password]')).toBeNull();
    expect(api.put).not.toHaveBeenCalled();expect(api.post).not.toHaveBeenCalled();
  });
  it('saves and prepares with the existing credential ID in a single action',()=>{
    const c=fixture().componentInstance;c.prepare();
    expect(api.put).toHaveBeenCalledWith('/kubernetes/environments/env/connection',{platformUrl:saved.platformUrl,credentialId:'saved'});
    expect(api.post).toHaveBeenCalledExactlyOnceWith('/kubernetes/environments/env/discover');
    expect(c.ready()).toBe(true);expect(c.message()).toContain('pronta');
  });
  it('fills the Platform address from the environment for the initial configuration',()=>{
    api.get.mockImplementation(path=>of(path==='/credentials'?{items:[]}:{...saved,configured:false,prepared:false,platformUrl:'',credentialId:''}));
    const c=fixture().componentInstance;
    expect(c.connection.platformUrl).toBe(saved.platformUrl);expect(c.connection.credentialId).toBe('');
    c.prepare();expect(api.put).not.toHaveBeenCalled();
  });
  it('keeps previous environment responses from overwriting another selected configuration',()=>{
    const pending=new Subject<KubernetesCapabilities>();api.get.mockReturnValueOnce(pending);
    const f=fixture();f.componentRef.setInput('environmentId','second');f.detectChanges();
    pending.next({...saved,credentialId:'old'});expect(f.componentInstance.connection.credentialId).toBe('saved');
  });
  it('allows read-only users to view configuration metadata without loading or changing credentials',()=>{
    TestBed.inject(SessionService).identity.update(i=>({...i!,permissions:['API_READ']}));
    const f=fixture();f.componentInstance.prepare();
    expect(f.nativeElement.querySelector('dl-credential-picker')).toBeNull();
    expect(api.get).not.toHaveBeenCalledWith('/credentials',expect.anything());
    expect(api.put).not.toHaveBeenCalled();expect(api.post).not.toHaveBeenCalled();
  });
});
