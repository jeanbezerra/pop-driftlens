import {TestBed} from '@angular/core/testing';
import {provideRouter} from '@angular/router';
import {of} from 'rxjs';
import {beforeEach,describe,expect,it,vi} from 'vitest';
import {ApiService} from '../core/api.service';
import {CredentialPickerComponent} from './credential-picker.component';

describe('Saved credential selection',()=>{
 let get:ReturnType<typeof vi.fn>;
 beforeEach(()=>{
  get=vi.fn(()=>of({items:[{id:'active',enabled:true,expires_at:null},{id:'disabled',enabled:false,expires_at:null},{id:'expired',enabled:true,expires_at:'2020-01-01T00:00:00Z'}],nextCursor:null}));
  TestBed.configureTestingModule({imports:[CredentialPickerComponent],providers:[provideRouter([]),{provide:ApiService,useValue:{get}}]});
 });
 it('requests only metadata for the required provider and kind, excluding unusable tokens',async()=>{
  const f=TestBed.createComponent(CredentialPickerComponent);f.componentRef.setInput('kind','PLATFORM_TOKEN');await f.whenStable();
  expect(get).toHaveBeenCalledWith('/credentials',expect.objectContaining({provider:'DYNATRACE',kind:'PLATFORM_TOKEN'}));
  expect(f.componentInstance.rows().map(r=>r.id)).toEqual(['active']);
 });
 it('propagates the credential id through Angular forms without a secret value',()=>{
  const c=TestBed.createComponent(CredentialPickerComponent).componentInstance;const changed=vi.fn();c.registerOnChange(changed);c.writeValue('initial');
  c.select({target:{value:'active'}} as unknown as Event);expect(changed).toHaveBeenCalledWith('active');expect(c.value()).toBe('active');
 });
});
