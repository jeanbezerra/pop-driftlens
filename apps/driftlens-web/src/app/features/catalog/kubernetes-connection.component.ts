import { ChangeDetectionStrategy, Component, DestroyRef, OnChanges, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { DatePipe } from '@angular/common';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { switchMap } from 'rxjs';
import { ApiService, errorMessage } from '../../core/api.service';
import { SessionService } from '../../core/session.service';
import { CredentialPickerComponent } from '../../shared/credential-picker.component';
import { ButtonComponent, InputComponent, NoticeComponent } from '../../shared/ui';
import { KubernetesCapabilities, KubernetesCatalog } from '../kubernetes/kubernetes.models';

@Component({
  selector:'dl-kubernetes-connection', standalone:true,
  imports:[FormsModule, DatePipe, CredentialPickerComponent, ButtonComponent, InputComponent, NoticeComponent],
  changeDetection:ChangeDetectionStrategy.OnPush,
  template:`<section class="section-content">
    <h3>Configuração Kubernetes</h3>
    <p class="field-hint">Os coletores reutilizam a credencial salva neste ambiente.</p>
    @if (loading()) { <p role="status">Carregando configuração salva…</p> }
    @else {
      @if (capabilities()?.configured) {
        <p>{{ ready() ? 'Pronta para uso nos coletores' : 'Preparação pendente' }}{{ capabilities()?.credentialName ? ' · ' + capabilities()?.credentialName : '' }}</p>
        @if (capabilities()?.catalog?.checkedAt) { <p class="field-hint">Verificada em {{ capabilities()?.catalog?.checkedAt | date:'dd/MM/yyyy HH:mm' }}</p> }
        <p class="field-hint">{{ capabilities()?.catalog?.clusters?.length || 0 }} clusters disponíveis na configuração.</p>
      }
      @if (capabilities()?.source === 'CLASSIC') {
        <p class="field-hint">A credencial de API do ambiente está em uso. Selecione este ambiente e o cluster ao criar a coleta.</p>
      } @else if (session.can('ENVIRONMENT_MANAGE')) {
        <dl-input label="URL da Platform" [(ngModel)]="connection.platformUrl" [ngModelOptions]="{standalone:true}" [disabled]="busy()" />
        <dl-credential-picker label="Credencial Platform cadastrada" kind="PLATFORM_TOKEN" [(ngModel)]="connection.credentialId" [ngModelOptions]="{standalone:true}" [disabled]="busy()" />
        <p class="field-hint">Salvar e preparar verifica o acesso e atualiza os clusters disponíveis para os coletores.</p>
        <dl-button appearance="primary" (pressed)="prepare()" [busy]="busy()" [disabled]="busy() || !connection.credentialId || !connection.platformUrl">Salvar e preparar</dl-button>
      }
    }
    <dl-notice [message]="error()" /><dl-notice kind="info" [message]="message()" />
  </section>`,
})
export class KubernetesConnectionComponent implements OnChanges {
  private readonly api=inject(ApiService);
  private readonly destroy=inject(DestroyRef);
  public readonly session=inject(SessionService);
  public readonly environmentId=input.required<string>();
  public readonly baseUrl=input('');
  public readonly prepared=output<void>();
  public readonly capabilities=signal<KubernetesCapabilities|null>(null);
  public readonly loading=signal(false);
  public readonly busy=signal(false);
  public readonly error=signal('');
  public readonly message=signal('');
  public connection={platformUrl:'',credentialId:''};
  private sequence=0;
  public ngOnChanges():void { this.load(); }
  public ready():boolean {
    const c=this.capabilities();
    return !!c?.configured && (c.prepared ?? !!c.catalog.clusters?.length);
  }
  private load():void {
    const request=++this.sequence;
    this.loading.set(true);this.busy.set(false);this.error.set('');this.message.set('');this.capabilities.set(null);
    this.connection={platformUrl:'',credentialId:''};
    this.api.get<KubernetesCapabilities>(`/kubernetes/environments/${this.environmentId()}/capabilities`).pipe(takeUntilDestroyed(this.destroy)).subscribe({
      next:c=>{if(request!==this.sequence)return;this.capabilities.set(c);
        this.connection={platformUrl:c.platformUrl || this.baseUrl().replace('.live.dynatrace.com','.apps.dynatrace.com'),credentialId:c.credentialId || ''};this.loading.set(false);},
      error:e=>{if(request===this.sequence){this.error.set(errorMessage(e));this.loading.set(false);}},
    });
  }
  public prepare():void {
    if(this.busy() || this.loading() || !this.session.can('ENVIRONMENT_MANAGE') || !this.connection.credentialId || !this.connection.platformUrl)return;
    const request=this.sequence,environment=this.environmentId(),connection={...this.connection};
    this.busy.set(true);this.error.set('');this.message.set('');
    this.api.put(`/kubernetes/environments/${environment}/connection`,connection).pipe(
      switchMap(()=>this.api.post<KubernetesCatalog>(`/kubernetes/environments/${environment}/discover`)),
      takeUntilDestroyed(this.destroy),
    ).subscribe({
      next:catalog=>{if(request!==this.sequence)return;this.capabilities.update(c=>c?{...c,configured:true,prepared:!!catalog.clusters.length,platformUrl:connection.platformUrl,credentialId:connection.credentialId,catalog}:null);
        this.busy.set(false);this.message.set(catalog.clusters.length?'Configuração pronta para selecionar nos coletores.':'Configuração salva, mas nenhum cluster está disponível. Verifique o acesso do ambiente.');this.prepared.emit();},
      error:e=>{if(request===this.sequence){this.busy.set(false);this.error.set(errorMessage(e));}},
    });
  }
}
