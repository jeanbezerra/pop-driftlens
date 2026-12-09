import {ChangeDetectionStrategy,Component,DestroyRef,effect,forwardRef,inject,input,signal} from '@angular/core';
import {ControlValueAccessor,FormsModule,NG_VALUE_ACCESSOR} from '@angular/forms';
import {RouterLink} from '@angular/router';
import {takeUntilDestroyed} from '@angular/core/rxjs-interop';
import {ApiService,errorMessage} from '../core/api.service';
import {Credential,usableCredential} from '../core/credentials';
import {Page} from '../core/models';
import {ButtonComponent,InputComponent} from './ui';
@Component({selector:'dl-credential-picker',standalone:true,imports:[FormsModule,RouterLink,ButtonComponent,InputComponent],
 providers:[{provide:NG_VALUE_ACCESSOR,useExisting:forwardRef(()=>CredentialPickerComponent),multi:true}],changeDetection:ChangeDetectionStrategy.OnPush,
 template:`<div class="credential-picker"><div class="credential-search"><dl-input label="Pesquisar credenciais" [(ngModel)]="search" [ngModelOptions]="{standalone:true}" placeholder="Nome da credencial" /><dl-button [busy]="loading()" [disabled]="disabled()" (pressed)="load()">Buscar</dl-button></div>
 <label class="field" [for]="fieldId">{{label()}}<select [id]="fieldId" [value]="value()" [disabled]="disabled()||loading()" (change)="select($event)" (blur)="onTouched()"><option value="">Selecione uma credencial salva</option>
 @if(value()&&!rows().some(hasValue)) {<option [value]="value()">Credencial selecionada</option>}
 @for(c of rows();track c.id){<option [value]="c.id">{{c.name}}</option>}</select></label>
 @if(more()){<small>Há mais resultados. Pesquise pelo nome para refinar a lista.</small>}
 @if(error()){<p class="small" role="alert">{{error()}}</p>}
 <a routerLink="/credenciais" class="small">Cadastrar ou gerenciar credenciais</a></div>`,
 styles:[`:host{display:block}.credential-picker{display:grid;gap:8px}.credential-search{display:grid;grid-template-columns:minmax(0,1fr) auto;align-items:end;gap:8px}`]})
export class CredentialPickerComponent implements ControlValueAccessor {
 private readonly api=inject(ApiService);private readonly destroy=inject(DestroyRef);
 public readonly provider=input('DYNATRACE');public readonly kind=input('API_TOKEN');public readonly label=input('Credencial');
 public readonly value=signal('');public readonly disabled=signal(false);public readonly rows=signal<Credential[]>([]);public readonly loading=signal(false);public readonly more=signal(false);public readonly error=signal('');
 public readonly fieldId="credential-"+crypto.randomUUID();
 public search='';private sequence=0;private onChange:(value:string)=>void=()=>{};public onTouched:()=>void=()=>{};
 public readonly hasValue=(c:Credential)=>c.id===this.value();
 public constructor(){effect(()=>{this.provider();this.kind();this.search='';this.load();});}
 public load():void {const sequence=++this.sequence;this.loading.set(true);this.error.set('');this.api.get<Page<Credential>>('/credentials',{provider:this.provider(),kind:this.kind(),search:this.search,limit:100}).pipe(takeUntilDestroyed(this.destroy)).subscribe({next:p=>{if(sequence!==this.sequence)return;this.rows.set(p.items.filter(usableCredential));this.more.set(!!p.nextCursor);this.loading.set(false);},error:e=>{if(sequence!==this.sequence)return;this.loading.set(false);this.error.set(errorMessage(e));}});}
 public select(event:Event):void {const value=(event.target as HTMLSelectElement).value;this.value.set(value);this.onChange(value);}
 public writeValue(value:unknown):void {this.value.set(typeof value==='string'?value:'');}
 public registerOnChange(fn:(value:string)=>void):void{this.onChange=fn;}public registerOnTouched(fn:()=>void):void{this.onTouched=fn;}public setDisabledState(value:boolean):void{this.disabled.set(value);}
}
