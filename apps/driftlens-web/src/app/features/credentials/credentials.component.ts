import {ChangeDetectionStrategy,Component,DestroyRef,OnDestroy,inject,signal} from '@angular/core';
import {DatePipe} from '@angular/common';import {FormsModule} from '@angular/forms';import {takeUntilDestroyed} from '@angular/core/rxjs-interop';
import {ApiService,errorMessage} from '../../core/api.service';import {Credential,CREDENTIAL_KINDS} from '../../core/credentials';import {Page,localDate} from '../../core/models';
import {ButtonComponent,InputComponent,ModalComponent,NoticeComponent,LoadingComponent} from '../../shared/ui';import {ProviderComponent} from '../../shared/provider.component';
@Component({standalone:true,imports:[DatePipe,FormsModule,ButtonComponent,InputComponent,ModalComponent,NoticeComponent,LoadingComponent,ProviderComponent],changeDetection:ChangeDetectionStrategy.OnPush,
 templateUrl:'./credentials.component.html',styles:[`.credential-filters{display:grid;grid-template-columns:2fr 1fr 1fr auto;gap:16px;align-items:end;padding:20px}.credential-table td{white-space:nowrap}.credential-state{font-weight:600}.credential-token-note{font-size:14px;color:var(--colorNeutralForeground2)}@media(max-width:1000px){.credential-filters{grid-template-columns:1fr 1fr}}`]})
export class CredentialsComponent implements OnDestroy {
 private readonly api=inject(ApiService);private readonly destroy=inject(DestroyRef);
 public readonly kinds=CREDENTIAL_KINDS;public readonly rows=signal<Credential[]>([]);public readonly loading=signal(false);public readonly saving=signal(false);public readonly editor=signal(false);public readonly error=signal('');public readonly formError=signal('');public readonly message=signal('');public readonly nextCursor=signal<string|null>(null);
 public search='';public provider='';public kind='';public page=1;private cursors:(string|undefined)[]=[undefined];private sequence=0;public editingId='';
 public form={name:'',provider:'DYNATRACE',kind:'API_TOKEN',secret:'',enabled:true,expiresAt:''};
 public constructor(){this.load();}
 public load(cursor=this.cursors.at(-1)):void{const sequence=++this.sequence;this.loading.set(true);this.error.set('');this.api.get<Page<Credential>>('/credentials',{provider:this.provider,kind:this.kind,search:this.search,limit:25,cursor}).pipe(takeUntilDestroyed(this.destroy)).subscribe({next:p=>{if(sequence!==this.sequence)return;this.rows.set(p.items);this.nextCursor.set(p.nextCursor??null);this.loading.set(false);},error:e=>{if(sequence!==this.sequence)return;this.loading.set(false);this.error.set(errorMessage(e));}});}
 public filter():void{this.cursors=[undefined];this.page=1;this.load();}public next():void{const cursor=this.nextCursor();if(cursor){this.cursors.push(cursor);this.page++;this.load(cursor);}}public previous():void{if(this.page>1){this.cursors.pop();this.page--;this.load();}}
 public kindLabel(provider:string,kind:string):string{return this.kinds[provider]?.find(k=>k.id===kind)?.label??kind;}
 public create():void{this.editingId='';this.form={name:'',provider:'DYNATRACE',kind:'API_TOKEN',secret:'',enabled:true,expiresAt:''};this.formError.set('');this.editor.set(true);}
 public edit(row:Credential):void{this.editingId=row.id;this.form={name:row.name,provider:row.provider_id,kind:row.kind,secret:'',enabled:row.enabled,expiresAt:row.expires_at?localDate(new Date(row.expires_at)):''};this.formError.set('');this.editor.set(true);}
 public providerChanged():void{if(!this.editingId)this.form.kind=this.kinds[this.form.provider]?.[0]?.id??'';}
 public close():void{if(this.saving())return;this.form.secret='';this.editor.set(false);}
 public save():void {
  if(this.saving())return;this.formError.set('');
  try{
   if(!this.form.name.trim()||this.form.name.length>100||!this.kinds[this.form.provider]?.some(k=>k.id===this.form.kind)||!this.editingId&&!this.form.secret.trim())throw new Error('Informe nome, tipo e token da credencial.');
   if(this.form.kind==='PLATFORM_TOKEN'&&this.form.secret.trim().startsWith('dt0c01.'))throw new Error('Este é um token da API clássica. Escolha API clássica; para Grail, cadastre um Platform token.');
   const body={...this.form,name:this.form.name.trim(),secret:this.form.secret.trim()||null,expiresAt:this.form.expiresAt?new Date(this.form.expiresAt).toISOString():null};
   this.saving.set(true);const request=this.editingId?this.api.put('/credentials/'+this.editingId,body):this.api.post('/credentials',body);
   request.pipe(takeUntilDestroyed(this.destroy)).subscribe({next:()=>{this.saving.set(false);this.close();this.message.set('Credencial salva. O valor do token não é exibido novamente.');this.load();},error:e=>{this.saving.set(false);this.formError.set(errorMessage(e));}});
  }catch(e){this.formError.set(errorMessage(e));}
 }
 public ngOnDestroy():void{this.form.secret='';}
}
