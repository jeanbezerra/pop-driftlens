import { ChangeDetectionStrategy, Component, DestroyRef, OnChanges, inject, input, output, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ApiService, errorMessage } from '../../core/api.service';
import { NoticeComponent } from '../../shared/ui';
import { KubernetesCapabilities } from '../kubernetes/kubernetes.models';
import { ConfigurationValues } from './collection-config';

@Component({
  selector: 'dl-kubernetes-collector-settings', standalone: true,
  imports: [FormsModule, RouterLink, NoticeComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (!environmentId()) { <p class="muted">Selecione uma configuração de ambiente.</p> }
    @else if (busy()) { <p role="status">Carregando configuração salva…</p> }
    @else if (!ready() && !error()) {
      <p>Não há clusters disponíveis com a credencial salva neste ambiente.</p>
      <a routerLink="/catalogo" [queryParams]="{environment:environmentId()}">Abrir configuração do ambiente</a>
    } @else if (ready()) {
      <p class="field-hint">Configuração do ambiente reutilizada{{ capabilities()?.credentialName ? ' · ' + capabilities()?.credentialName : '' }}.</p>
      <label class="field">Cluster<select [ngModel]="values()['clusterUid']" (ngModelChange)="selectCluster($event)" [ngModelOptions]="{standalone:true}" [disabled]="disabled() || busy()" required>
        <option value="">Selecione um cluster descoberto</option>
        @if (values()['clusterUid'] && !clusterKnown()) { <option [value]="values()['clusterUid']">{{ values()['clusterUid'] }} · verificar acesso</option> }
        @for (cluster of capabilities()?.catalog?.clusters; track cluster.uid) { <option [value]="cluster.uid">{{ cluster.name }} · {{ cluster.uid }}</option> }
      </select></label>
      @if (capabilities()?.catalog?.clustersTruncated) { <dl-notice kind="info" message="A configuração contém uma lista parcial de clusters." /> }
      <details class="advanced-collection-config"><summary>Opções da coleta</summary>
        <label class="field">Namespaces (opcional)<textarea [ngModel]="values()['namespaces']" (ngModelChange)="update('namespaces',$event)" [ngModelOptions]="{standalone:true}" rows="3" [disabled]="disabled()" placeholder="Um namespace por linha"></textarea>
          <small>Deixe vazio para todos os namespaces acessíveis. Até 20 selecionados.</small>
        </label>
      <label class="field">Janela móvel em segundos<input type="number" [ngModel]="values()['lookbackSeconds']" (ngModelChange)="update('lookbackSeconds', $event)" [ngModelOptions]="{standalone:true}" min="300" max="86400" [disabled]="disabled()" required />
        <small>Entre 300 e 86400 segundos. Cada execução consulta esse período até o instante em que é enfileirada.</small>
      </label>
      <fieldset [disabled]="disabled()"><legend>Fontes da coleta</legend>

        <label class="checkbox-field"><input type="checkbox" [ngModel]="values()['events']" (ngModelChange)="update('events', $event)" [ngModelOptions]="{standalone:true}" />Incluir eventos associados</label>
        <label class="checkbox-field"><input type="checkbox" [ngModel]="values()['stability']" (ngModelChange)="update('stability', $event)" [ngModelOptions]="{standalone:true}" />Incluir reinícios e OOM</label>
      </fieldset>
      </details>
      <p class="field-hint">A execução é feita pelo serviço conforme o agendamento. Fontes indisponíveis aparecem na cobertura do resultado.</p>
    }
    <dl-notice [message]="error()" />
  `,
})
export class KubernetesCollectorSettingsComponent implements OnChanges {
  private readonly api = inject(ApiService);
  private readonly destroy = inject(DestroyRef);
  public readonly environmentId = input.required<string>();
  public readonly disabled = input(false);
  public readonly values = input.required<ConfigurationValues>();
  public readonly valuesChange = output<ConfigurationValues>();
  public readonly busyChange = output<boolean>();
  public readonly readyChange = output<boolean>();
  public readonly capabilities = signal<KubernetesCapabilities | null>(null);
  public readonly busy = signal(false);
  public readonly error = signal('');
  private sequence = 0;
  private loadedEnvironment = '';
  public ngOnChanges(): void {
    if (this.environmentId() === this.loadedEnvironment) return;
    this.loadedEnvironment = this.environmentId();
    this.loadCapabilities();
  }
  private setBusy(value: boolean): void { this.busy.set(value); this.busyChange.emit(value); }
  private loadCapabilities(): void {
    const request = ++this.sequence;
    this.capabilities.set(null); this.error.set(''); this.readyChange.emit(false);
    this.setBusy(false);
    if (!this.environmentId()) return;
    this.setBusy(true);
    this.api.get<KubernetesCapabilities>(`/kubernetes/environments/${this.environmentId()}/capabilities`).pipe(takeUntilDestroyed(this.destroy)).subscribe({
      next: result => { if (request !== this.sequence) return; this.capabilities.set(result); this.setBusy(false); this.readyChange.emit(this.ready());
        if (!this.disabled() && !this.values()['clusterUid'] && this.ready() && result.catalog.clusters?.length === 1)
          this.valuesChange.emit({...this.values(), clusterUid:result.catalog.clusters[0].uid}); },
      error: e => { if (request === this.sequence) { this.error.set(errorMessage(e)); this.setBusy(false); } },
    });
  }
  public update(key: string, value: string | boolean | number | null): void {
    if (this.disabled()) return;
    this.valuesChange.emit({ ...this.values(), [key]: typeof value === 'boolean' ? value : String(value ?? '') });
  }
  public clusterKnown(): boolean { return !!this.capabilities()?.catalog?.clusters?.some(c => c.uid === this.values()['clusterUid']); }
  public selectCluster(cluster: string): void {
    if (this.disabled()) return;
    this.valuesChange.emit({ ...this.values(), clusterUid: cluster, namespaces: '' });
  }
  public ready(): boolean {
    const c = this.capabilities();
    return !!c?.configured && !!c.catalog.clusters?.length && (c.prepared ?? true);
  }
}
