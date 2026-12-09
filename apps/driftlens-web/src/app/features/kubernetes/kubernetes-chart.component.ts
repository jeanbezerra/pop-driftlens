import { AfterViewInit, ChangeDetectionStrategy, Component, ElementRef, OnDestroy, computed, effect, input, output, signal, viewChild, untracked } from '@angular/core';
import ptBR from 'echarts/lib/i18n/langPT-br.js';
import { init, use, registerLocale, type EChartsType } from 'echarts/core';
import { LineChart, BarChart, ScatterChart, CustomChart } from 'echarts/charts';
import { GridComponent, TooltipComponent, LegendComponent, DataZoomComponent, AriaComponent } from 'echarts/components';
import { CanvasRenderer } from 'echarts/renderers';
import { ButtonComponent } from '../../shared/ui';
import { ChartColors, ChartMode, ChartView, eventChart, healthChart, metricChart } from './kubernetes-charts';
import { KubernetesAnalysis } from './kubernetes.models';
registerLocale('PT-br', ptBR);
use([LineChart, BarChart, ScatterChart, CustomChart, GridComponent, TooltipComponent, LegendComponent, DataZoomComponent, AriaComponent, CanvasRenderer]);
@Component({ selector: 'dl-kubernetes-chart', standalone: true, imports: [ButtonComponent], changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<p class="muted small" [id]="descriptionId">{{ view()?.description }}</p>
    @if (!view()?.rows?.length) { <p class="empty-state">Sem amostras para esta visão e seleção.</p> }
    <div #canvas class="kube-chart" [hidden]="!view()?.rows?.length" role="img" [attr.aria-label]="title()" [attr.aria-describedby]="descriptionId"></div>
    @if (mode() === 'health' && (view()?.totalTracks || 0) > 15) {
      <div class="pagination" aria-label="Navegação dos workloads da timeline"><span>{{view()?.totalTracks}} faixas avaliadas · página {{trackPage() + 1}}</span>
      <dl-button [disabled]="trackPage() === 0" (pressed)="setTrackPage(trackPage() - 1)">Workloads anteriores</dl-button>
      <dl-button [disabled]="(trackPage() + 1) * 15 >= (view()?.totalTracks || 0)" (pressed)="setTrackPage(trackPage() + 1)">Próximos workloads</dl-button></div>
    }
    <details class="chart-values"><summary>Ver dados do gráfico em tabela</summary>
      <div class="table-scroll" tabindex="0" aria-label="Valores do gráfico"><table><thead><tr>@for (header of view()?.headers; track header) { <th scope="col">{{ header }}</th> }</tr></thead>
        <tbody>@for (row of tableRows(); track $index) { <tr>@for (cell of row; track $index) { <td>{{ cell }}</td> }</tr> }</tbody></table></div>
      <div class="pagination"><span>{{ view()?.rows?.length || 0 }} linhas · página {{ page() + 1 }}</span>
        <dl-button [disabled]="page() === 0" (pressed)="page.set(page() - 1)">Anterior</dl-button>
        <dl-button [disabled]="(page() + 1) * 50 >= (view()?.rows?.length || 0)" (pressed)="page.set(page() + 1)">Próxima</dl-button></div>
    </details>`,
  styles: [`.kube-chart { width:100%; height:420px; min-width:0; } :host { display:block; min-width:0; } .chart-values { margin-block-start:16px; } summary {cursor:pointer;} @media(max-width:900px) { .kube-chart {height:360px;} }`] })
export class KubernetesChartComponent implements AfterViewInit, OnDestroy {
  public readonly analysis = input.required<KubernetesAnalysis>();
  public readonly mode = input<ChartMode>('health');
  public readonly title = input('Evidências temporais');
  public readonly namespace = input('');
  public readonly workload = input('');
  public readonly selectedEvent = output<string>();
  public readonly descriptionId = 'chart-' + crypto.randomUUID();
  public readonly page = signal(0);
  public readonly trackPage = signal(0);
  public readonly view = signal<ChartView | null>(null);
  public readonly tableRows = computed(() => this.view()?.rows.slice(this.page() * 50, (this.page() + 1) * 50) ?? []);
  private readonly canvas = viewChild.required<ElementRef<HTMLDivElement>>('canvas');
  private chart?: EChartsType;
  private observer?: ResizeObserver;
  private colors?: ChartColors;
  public constructor() { effect(() => { const a = this.analysis(); const mode = this.mode(); const ns = this.namespace(); const w = this.workload(); if (this.chart && this.colors) { this.trackPage.set(0); untracked(() => this.draw(a, mode, ns, w)); } }); }
  public ngAfterViewInit(): void {
    const host = this.canvas().nativeElement;
    const styles = getComputedStyle(host);
    const token = (name: string, fallback = styles.color) => styles.getPropertyValue(name).trim() || fallback;
    this.colors = { text: styles.color, muted: token('--colorNeutralForeground2'), grid: token('--colorNeutralStroke2'), brand: token('--colorBrandForeground1'),
      success: token('--colorStatusSuccessForeground1'), warning: token('--colorStatusWarningForeground1'), danger: token('--colorStatusDangerForeground1'),
      unknown: token('--colorNeutralForeground3'), background: token('--colorNeutralBackground1', 'white') };
    this.chart = init(host, undefined, { renderer: 'canvas', locale: 'PT-br' });
    this.chart.on('click', (event) => { if (this.mode() === 'events' && Array.isArray(event.data) && typeof event.data[3] === 'string') this.selectedEvent.emit(event.data[3]); });
    this.observer = new ResizeObserver(() => this.chart?.resize()); this.observer.observe(host);
    this.draw(this.analysis(), this.mode(), this.namespace(), this.workload());
  }
  public setTrackPage(page:number):void { this.trackPage.set(Math.max(0,page)); this.draw(this.analysis(),this.mode(),this.namespace(),this.workload()); }
  private draw(a: KubernetesAnalysis, mode: ChartMode, ns: string, w: string): void {
    if (!a.health || !this.colors) return;
    const view = mode === 'health' ? healthChart(a.health, a.scope, this.colors, ns, w, this.trackPage() * 15) : mode === 'events' ? eventChart(a.events ?? [], a.scope, this.colors, ns, w) : metricChart(a.metrics ?? [], a.scope, mode, this.colors, ns, w);
    this.page.set(0); this.view.set(view); this.chart?.setOption(view.option, { notMerge: true });
    queueMicrotask(() => this.chart?.resize());
  }
  public ngOnDestroy(): void { this.observer?.disconnect(); this.chart?.dispose(); }
}
