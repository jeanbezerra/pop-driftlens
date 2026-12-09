import type { ComposeOption } from 'echarts/core';

import type { LineSeriesOption, BarSeriesOption, ScatterSeriesOption, CustomSeriesOption } from 'echarts/charts';

import type { GridComponentOption, TooltipComponentOption, LegendComponentOption, DataZoomComponentOption, AriaComponentOption } from 'echarts/components';

import { KubernetesHealth, KubernetesMetric, KubernetesScope, KubernetesEvent, HEALTH_LABELS } from './kubernetes.models';

export type KubernetesChartOption = ComposeOption<LineSeriesOption | BarSeriesOption | ScatterSeriesOption | CustomSeriesOption | GridComponentOption | TooltipComponentOption | LegendComponentOption | DataZoomComponentOption | AriaComponentOption>;

export interface ChartView { option: KubernetesChartOption; headers: string[]; rows: (string | number)[][]; description: string; totalTracks?: number; }

export interface ChartColors { text: string; muted: string; grid: string; brand: string; success: string; warning: string; danger: string; unknown: string; background: string; }

export type ChartMode = 'health' | 'events' | 'availability' | 'stability';

export function healthChart(health: KubernetesHealth, scope: KubernetesScope, colors: ChartColors, namespace = '', workload = '', offset = 0): ChartView {

  const eligible = health.tracks.filter((t, i) => i === 0 ? !namespace && !workload : (!namespace || t.namespace === namespace) && (!workload || t.resource === workload));

  const rank = (states: string[]) => states.includes('CRITICAL') ? 4 : states.includes('DEGRADED') ? 3 : states.includes('ATTENTION') ? 2 : states.includes('INCONCLUSIVE') ? 1 : 0;
  eligible.sort((a,b) => !a.namespace ? -1 : !b.namespace ? 1 : rank(b.states) - rank(a.states) || a.namespace.localeCompare(b.namespace) || a.resource.localeCompare(b.resource));
  const begin = Math.max(0, Math.min(offset, Math.max(0, Math.ceil(eligible.length / 15) - 1) * 15));
  const tracks = eligible.slice(begin, begin + 15);

  const labels = tracks.map((t, i) => i === 0 && !t.namespace ? 'Escopo analisado' : [t.namespace, t.resource].filter(Boolean).join(' / '));

  const palette: Record<string, string> = { HEALTHY: colors.success, ATTENTION: colors.warning, DEGRADED: colors.danger, CRITICAL: colors.danger, INCONCLUSIVE: colors.unknown };

  const rows: (string | number)[][] = [];

  const series: CustomSeriesOption[] = Object.keys(palette).map((state) => {

    const data: [number, number, number, string][] = [];

    tracks.forEach((track, index) => {

      let begin = 0;

      for (let i = 1; i <= track.states.length; i++) {

        if (i < track.states.length && track.states[i] === track.states[begin]) continue;

        const from = Math.max(Date.parse(scope.from), Date.parse(track.from) + begin * track.intervalMillis);

        const to = Math.min(Date.parse(scope.to), Date.parse(track.from) + i * track.intervalMillis);

        if (track.states[begin] === state && to > from) {

          data.push([index, from, to, HEALTH_LABELS[state]]);

          rows.push([labels[index], new Date(from).toLocaleString('pt-BR'), new Date(to).toLocaleString('pt-BR'), HEALTH_LABELS[state]]);

        }

        begin = i;

      }

    });

    return { type: 'custom', clip: true, name: HEALTH_LABELS[state], data, encode: { x: [1, 2], y: 0, tooltip: [3] },

      renderItem: (_params, api) => {

        const first = api.coord([api.value(1), api.value(0)]);

        const last = api.coord([api.value(2), api.value(0)]);

        const size = api.size?.([0, 1]);

        const height = Math.min(22, Array.isArray(size) ? Math.abs(size[1]) * 0.65 : 20);

        return { type: 'rect', shape: { x: first[0], y: first[1] - height / 2, width: Math.max(1, last[0] - first[0]), height },

          style: { fill: palette[state], stroke: colors.background, lineWidth: state === 'INCONCLUSIVE' ? 2 : 0, lineDash: state === 'INCONCLUSIVE' ? [3, 3] : [] } };

      } };

  });

  return { option: { ...base(scope, colors), legend: { top: 0, textStyle: { color: colors.text } }, grid: { left: 200, right: 24, top: 52, bottom: 70 },

    yAxis: { type: 'category', inverse: true, data: labels, axisTick: { show: false }, axisLine: { show: false }, axisLabel: { color: colors.text, width: 180, overflow: 'truncate' } }, series },

    headers: ['Recurso', 'Início', 'Fim', 'Estado'], rows, totalTracks: eligible.length,

    description: `Estados avaliados a partir das evidências. Faixas ${eligible.length ? begin + 1 : 0}–${begin + tracks.length} de ${eligible.length}. Recursos com degradação aparecem primeiro. Inconclusivo representa falta de evidência, não recuperação.` };

}

function base(scope: KubernetesScope, c: ChartColors): KubernetesChartOption {

  return { animation: false, textStyle: { fontFamily: 'Segoe UI, sans-serif', color: c.text }, aria: { enabled: true },

    tooltip: { trigger: 'item', renderMode: 'richText', backgroundColor: c.background, textStyle: { color: c.text }, confine: true },

    grid: { left: 60, right: 24, top: 58, bottom: 70, outerBoundsMode: 'same', outerBoundsContain: 'axisLabel' },

    xAxis: { type: 'time', min: Date.parse(scope.from), max: Date.parse(scope.to), axisLabel: { color: c.muted }, axisLine: { lineStyle: { color: c.grid } }, splitLine: { show: false } },

    yAxis: { type: 'value', min: 0, axisLabel: { color: c.muted }, splitLine: { lineStyle: { color: c.grid } } },

    dataZoom: [{ type: 'slider', bottom: 8, height: 22, filterMode: 'weakFilter', showDataShadow: false }, { type: 'inside', filterMode: 'weakFilter' }] };

}

export function metricChart(metrics: KubernetesMetric[], scope: KubernetesScope, mode: 'availability' | 'stability', c: ChartColors, namespace = '', workload = ''): ChartView {

  const filtered = metrics.filter((m) => (!namespace || m.namespace === namespace) && (!workload || (m.kind.toLowerCase() + '/' + m.workload) === workload));

  const series: (LineSeriesOption | BarSeriesOption)[] = [];

  const rows: (string | number)[][] = [];

  const keys = mode === 'availability' ? ['ready', 'notReady'] : ['dt.kubernetes.container.restarts', 'dt.kubernetes.container.oom_kills'];

  keys.forEach((key, index) => {

    const candidates = filtered.filter((m) => mode === 'availability' ? m.key === 'dt.kubernetes.pods' && !['Succeeded', 'Failed'].includes(m.phase) && (m.condition === 'Ready') === (key === 'ready') : m.key === key);

    const times = new Set<number>();
    candidates.forEach(m => m.values.forEach((_v, i) => times.add(Date.parse(m.from) + i * m.intervalMillis)));
    const points = new Map<number, number | null>();
    for (const at of times) {
      let total = 0; let missing = false;
      for (const m of candidates) {
        const index = (at - Date.parse(m.from)) / m.intervalMillis;
        const value = Number.isInteger(index) && index >= 0 ? m.values[index] : null;
        if (value === null || value === undefined) missing = true; else total += value;
      }
      points.set(at, missing ? null : total);
    }
    const name = mode === 'availability' ? index === 0 ? 'Pods prontos' : 'Pods não prontos' : index === 0 ? 'Reinícios' : 'OOM kills';

    const data = [...points].sort(([a], [b]) => a - b);

    data.forEach(([at, value]) => rows.push([new Date(at).toLocaleString('pt-BR'), name, value === null ? 'Sem dados' : value]));

    series.push(mode === 'availability'

      ? { type: 'line', name, data, showSymbol: false, connectNulls: false, lineStyle: { width: 2, type: index ? 'dashed' : 'solid' }, itemStyle: { color: index ? c.danger : c.brand } }

      : { type: 'bar', name, data, itemStyle: { color: index ? c.danger : c.brand, decal: index ? { symbol: 'rect' } : undefined }, barMaxWidth: 14 });

  });

  return { option: { ...base(scope, c), tooltip: { trigger: 'axis', renderMode: 'richText', confine: true, backgroundColor: c.background, textStyle: { color: c.text } },

    legend: { top: 0, textStyle: { color: c.text } }, yAxis: { type: 'value', min: 0, name: mode === 'availability' ? 'Pods (média no intervalo)' : 'Contagem no intervalo', splitLine: { lineStyle: { color: c.grid } } }, series },

    headers: ['Horário', 'Sinal', 'Valor'], rows,

    description: mode === 'availability' ? 'Readiness dos pods no período. Réplicas desejadas da topologia atual não são projetadas no passado. Lacunas permanecem sem dados.' : 'Reinícios e OOM são sinais separados. A contagem de registros de eventos não substitui essas métricas.' };

}



export function eventChart(events: KubernetesEvent[], scope: KubernetesScope, c: ChartColors, namespace = '', workload = ''): ChartView {

  const selected = events.filter((e) => (!namespace || e.namespace === namespace) && (!workload || (e.workloadKind + '/' + e.workload) === workload));

  const labels = [...new Set(selected.map((e) => [e.namespace, e.resource || e.kind || 'Sem associação'].filter(Boolean).join(' / ')))].slice(0, 15);

  const rows = selected.map((e) => [new Date(e.lastSeen).toLocaleString('pt-BR'), e.resource || e.kind, e.reason, e.countKnown ? e.occurrences : 'Contagem agregada / parcial']);

  const series: ScatterSeriesOption[] = ['Warning', 'Normal'].map((type) => ({ type: 'scatter', name: type === 'Warning' ? 'Warning / outros' : 'Normal',

    symbol: type === 'Warning' ? 'triangle' : 'circle', symbolSize: 11, itemStyle: { color: type === 'Warning' ? c.warning : c.brand },

    dimensions: ['Horário', 'Recurso', 'Motivo', 'id'], encode: { x: 0, y: 1, tooltip: [0, 2] },

    data: selected.filter((e) => type === 'Normal' ? e.type === 'Normal' : e.type !== 'Normal').map((e) => [Date.parse(e.lastSeen), labels.indexOf([e.namespace, e.resource || e.kind || 'Sem associação'].filter(Boolean).join(' / ')), e.reason, e.id]).filter((d) => Number(d[1]) >= 0) }));

  return { option: { ...base(scope, c), grid: { left: 200, right: 24, top: 52, bottom: 70 }, legend: { top: 0, textStyle: { color: c.text } },

    yAxis: { type: 'category', inverse: true, data: labels, axisLabel: { color: c.text, width: 180, overflow: 'truncate' }, axisLine: { show: false }, axisTick: { show: false } }, series },

    headers: ['Última ocorrência', 'Recurso', 'Motivo', 'Ocorrências'], rows,

    description: `Última ocorrência ou observação informada pelo Dynatrace para cada evento agrupado. ${selected.length} eventos; até 15 recursos no gráfico. Consulte primeira/última ocorrência e mensagem na tabela; não representa o instante de cada repetição.` };

}

