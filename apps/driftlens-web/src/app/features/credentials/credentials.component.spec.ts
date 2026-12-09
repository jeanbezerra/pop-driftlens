import {TestBed} from '@angular/core/testing';
import {provideRouter} from '@angular/router';
import {of, Subject} from 'rxjs';
import {beforeEach,describe,expect,it,vi} from 'vitest';
import {ApiService} from '../../core/api.service';
import {Credential} from '../../core/credentials';
import {Page} from '../../core/models';
import {CredentialsComponent} from './credentials.component';

describe('Encrypted credential management',()=>{
 let api:{get:ReturnType<typeof vi.fn>;post:ReturnType<typeof vi.fn>;put:ReturnType<typeof vi.fn>};
 const row:Credential={id:'saved',name:'Production',provider_id:'DYNATRACE',kind:'API_TOKEN',enabled:true,expires_at:null,created_at:'2026-12-01T00:00:00Z',updated_at:'2026-12-01T00:00:00Z'};
 beforeEach(async()=>{
  api={get:vi.fn(()=>of({items:[row],nextCursor:null})),post:vi.fn(()=>of({id:'new'})),put:vi.fn(()=>of({id:'saved'}))};
  TestBed.configureTestingModule({imports:[CredentialsComponent],providers:[provideRouter([]),{provide:ApiService,useValue:api}]});
  await TestBed.compileComponents();
 });
 it('preserves an existing token when updating only metadata',()=>{
  const c=TestBed.createComponent(CredentialsComponent).componentInstance;c.edit(row);c.form.name='Renamed';c.save();
  expect(api.put).toHaveBeenCalledWith('/credentials/saved',expect.objectContaining({name:'Renamed',secret:null}));
  expect(c.form.secret).toBe('');expect(c.editor()).toBe(false);
 });
 it('clears a newly submitted token after success and when closing the editor',()=>{
  const c=TestBed.createComponent(CredentialsComponent).componentInstance;c.create();c.form.name='Test';c.form.secret='synthetic-token-for-test';c.save();
  expect(api.post).toHaveBeenCalledWith('/credentials',expect.objectContaining({secret:'synthetic-token-for-test'}));
  expect(c.form.secret).toBe('');c.create();c.form.secret='another-synthetic-value';c.close();expect(c.form.secret).toBe('');
 });
 it('rejects a classic Dynatrace token for a Platform credential before sending it',()=>{
  const c=TestBed.createComponent(CredentialsComponent).componentInstance;c.create();c.form.name='Wrong kind';c.form.kind='PLATFORM_TOKEN';c.form.secret='dt0c01.synthetic-for-test';c.save();
  expect(api.post).not.toHaveBeenCalled();expect(c.formError()).toContain('API clássica');
 });
 it('does not replace filtered results with a stale response',()=>{
  const c=TestBed.createComponent(CredentialsComponent).componentInstance;const old=new Subject<Page<Credential>>();api.get.mockReturnValueOnce(old);c.load();
  api.get.mockReturnValueOnce(of({items:[],nextCursor:null}));c.search='Absent';c.filter();old.next({items:[row],nextCursor:'old'});
  expect(c.rows()).toEqual([]);expect(c.nextCursor()).toBeNull();
 });
});
