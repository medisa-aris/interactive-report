import { css, html, LitElement, nothing, svg, type TemplateResult } from 'lit';

interface Point {
  label: string;
  value: number;
}

/** A pie shows this many slices at most; the rest is combined. */
const MAX_SLICES = 7;

/**
 * Chart for interactive reports. Draws bars, columns, lines, areas and pies as SVG, without dependencies.
 *
 * Fires `point-click` with the index of the point in `points`.
 */
class IrChart extends LitElement {
  static properties = {
    type: {},
    horizontal: { type: Boolean },
    points: { attribute: false },
    labelTitle: {},
    valueTitle: {},
    otherText: {},
    language: {},
    separators: {},
    _width: { state: true },
    _active: { state: true },
  };

  declare type: 'BAR' | 'LINE' | 'AREA' | 'PIE';
  declare horizontal: boolean;
  declare points: Point[];
  declare labelTitle: string;
  declare valueTitle: string;
  declare otherText: string;
  declare language: string;
  /** Decimal and grouping separator of the server, whose locale data can differ from the browser's. */
  declare separators: string;
  declare _width: number;
  declare _active: number;

  private resizeObserver = new ResizeObserver(([entry]) => {
    // Drawing in the next frame keeps the browser from reporting a resize loop.
    requestAnimationFrame(() => (this._width = Math.floor(entry.contentRect.width)));
  });

  constructor() {
    super();
    this.type = 'BAR';
    this.horizontal = false;
    this.points = [];
    this.labelTitle = '';
    this.valueTitle = '';
    this.otherText = 'Other';
    this.language = '';
    this.separators = '';
    this._width = 0;
    this._active = -1;
  }

  static styles = css`
    :host {
      --s1: var(--ir-chart-1, light-dark(#257de0, #338ced));
      --s2: var(--ir-chart-2, light-dark(#f47230, #e76624));
      --s3: var(--ir-chart-3, light-dark(#00b894, #00a888));
      --s4: var(--ir-chart-4, light-dark(#f2a600, #d28e05));
      --s5: var(--ir-chart-5, light-dark(#ee7fac, #e24d8b));
      --s6: var(--ir-chart-6, light-dark(#008a17, #0aac23));
      --s7: var(--ir-chart-7, light-dark(#6a4ce2, #9887ef));
      --s8: light-dark(#8a8a8a, #8f8f8f);
      --surface: var(--vaadin-background-color, light-dark(#fff, #191919));
      --ink: var(--vaadin-text-color, light-dark(#191919, #efefef));
      --ink-2: var(--vaadin-text-color-secondary, light-dark(#666, #9c9c9c));
      --grid: var(--vaadin-border-color-secondary, light-dark(#e4e4e4, #333));
      display: block;
      position: relative;
      font-size: 0.8125rem;
      color: var(--ink);
    }
    .scroll {
      overflow-x: auto;
    }
    svg {
      display: block;
      outline: none;
    }
    text {
      fill: var(--ink-2);
      font-variant-numeric: tabular-nums;
    }
    text.value {
      fill: var(--ink);
    }
    .gridline {
      stroke: var(--grid);
    }
    .mark {
      fill: var(--s1);
      cursor: pointer;
    }
    .hit {
      fill: transparent;
      cursor: pointer;
    }
    .dim {
      opacity: 0.45;
    }
    .line {
      fill: none;
      stroke: var(--s1);
      stroke-width: 2;
      stroke-linejoin: round;
      stroke-linecap: round;
    }
    .area {
      fill: var(--s1);
      opacity: 0.1;
    }
    .dot {
      fill: var(--s1);
      stroke: var(--surface);
      stroke-width: 2;
      pointer-events: none;
    }
    .cross {
      stroke: var(--ink-2);
      pointer-events: none;
    }
    .slice {
      stroke: var(--surface);
      stroke-width: 2;
      cursor: pointer;
    }
    svg:focus-visible {
      outline: 2px solid var(--s1);
      outline-offset: 2px;
    }
    .tooltip {
      position: absolute;
      z-index: 1;
      pointer-events: none;
      background: var(--surface);
      border: 1px solid var(--grid);
      border-radius: 6px;
      box-shadow: 0 4px 12px rgb(0 0 0 / 0.15);
      padding: 6px 10px;
      max-width: 260px;
      transform: translate(-50%, calc(-100% - 10px));
    }
    .tooltip strong {
      display: block;
      font-size: 0.9375rem;
    }
    .tooltip span {
      color: var(--ink-2);
    }
    .pie {
      display: flex;
      flex-wrap: wrap;
      gap: 24px;
      align-items: center;
      justify-content: center;
      padding: 16px 0;
    }
    ul {
      list-style: none;
      margin: 0;
      padding: 0;
      min-width: 200px;
    }
    li {
      display: grid;
      grid-template-columns: 12px 1fr auto auto;
      gap: 10px;
      align-items: center;
      padding: 4px 0;
      font-variant-numeric: tabular-nums;
    }
    li i {
      width: 12px;
      height: 12px;
      border-radius: 3px;
    }
    li span:last-child {
      color: var(--ink-2);
      text-align: end;
      min-width: 3.5em;
    }
    .live {
      position: absolute;
      width: 1px;
      height: 1px;
      overflow: hidden;
      clip-path: inset(50%);
    }
  `;

  connectedCallback() {
    super.connectedCallback();
    this.resizeObserver.observe(this);
  }

  disconnectedCallback() {
    super.disconnectedCallback();
    this.resizeObserver.disconnect();
  }

  private format(value: number, compact = false): string {
    return this.localize(value, {
      maximumFractionDigits: Math.abs(value) < 10 ? 2 : 1,
      notation: compact && Math.abs(value) >= 10_000 ? 'compact' : 'standard',
    });
  }

  private localize(value: number, options: Intl.NumberFormatOptions): string {
    const [decimal, group] = this.separators;
    return new Intl.NumberFormat(this.language || undefined, options)
      .formatToParts(value)
      .map((part) => (part.type === 'decimal' ? decimal : part.type === 'group' ? group : undefined) ?? part.value)
      .join('');
  }

  /** Round tick values that cover all points and zero. */
  private ticks(): number[] {
    const values = this.points.map((p) => p.value);
    const low = Math.min(0, ...values);
    const high = Math.max(0, ...values);
    const raw = (high - low || 1) / 5;
    const power = 10 ** Math.floor(Math.log10(raw));
    const step = [1, 2, 2.5, 5, 10].map((m) => m * power).find((s) => s >= raw)!;
    const result: number[] = [];
    for (let i = Math.floor(low / step); i <= Math.ceil(high / step); i++) {
      result.push(Number((i * step).toPrecision(12)));
    }
    return result;
  }

  private static shorten(text: string, max: number): string {
    return text.length > max ? `${text.slice(0, max - 1)}…` : text;
  }

  private click(index: number) {
    if (index >= 0 && index < this.points.length) {
      this.dispatchEvent(new CustomEvent('point-click', { detail: { index } }));
    }
  }

  private keydown(event: KeyboardEvent, count: number) {
    const move = { ArrowRight: 1, ArrowDown: 1, ArrowLeft: -1, ArrowUp: -1 }[event.key];
    if (move) {
      this._active = (Math.max(this._active, move > 0 ? -1 : 0) + move + count) % count;
    } else if (event.key === 'Enter' || event.key === ' ') {
      this.click(this._active);
    } else if (event.key === 'Escape') {
      this._active = -1;
    } else {
      return;
    }
    event.preventDefault();
  }

  private hover(index: number) {
    return {
      enter: () => {
        this._active = index;
      },
      leave: () => {
        this._active = -1;
      },
    };
  }

  private summary(): string {
    return [this.valueTitle, this.labelTitle].filter(Boolean).join(' / ');
  }

  /** The tooltip, placed over a point inside the scrolled area. */
  private tooltip(x: number, y: number, point: Point, extra = ''): TemplateResult {
    const left = Math.min(Math.max(x, 70), Math.max(this._width - 70, 70));
    return html`<div class="tooltip" style="left:${left}px;top:${Math.max(y, 50)}px">
      <strong>${this.format(point.value)}${extra}</strong><span>${point.label}</span>
    </div>`;
  }

  render() {
    if (!this._width || !this.points.length) {
      return nothing;
    }
    const active = this.points[this._active];
    return html`${this.type === 'PIE'
        ? this.pie()
        : this.type === 'BAR' && this.horizontal
          ? this.bars()
          : this.columns()}
      <div class="live" aria-live="polite">${active ? `${active.label}: ${this.format(active.value)}` : ''}</div>`;
  }

  private bars() {
    const ticks = this.ticks();
    const longest = Math.max(...this.points.map((p) => p.label.length));
    const labelWidth = Math.min(Math.max(longest * 7 + 12, 60), this._width * 0.4, 220);
    const left = labelWidth + (this.labelTitle ? 20 : 0);
    const right = 64;
    const band = 32;
    const height = this.points.length * band;
    const plot = Math.max(this._width - left - right, 50);
    const [low, high] = [ticks[0], ticks[ticks.length - 1]];
    const x = (v: number) => left + ((v - low) / (high - low)) * plot;
    const every = Math.ceil((ticks.length * 56) / plot);
    const a = this._active;
    return html`<svg
        width=${this._width}
        height=${height + (this.valueTitle ? 48 : 28)}
        tabindex="0"
        role="img"
        aria-label=${this.summary()}
        @keydown=${(e: KeyboardEvent) => this.keydown(e, this.points.length)}
        @blur=${this.hover(-1).leave}
      >
        ${ticks.map(
          (t, i) => svg`<line class="gridline" x1=${x(t)} x2=${x(t)} y1="0" y2=${height}></line>
            ${i % every === 0 ? svg`<text x=${x(t)} y=${height + 18} text-anchor="middle">${this.format(t, true)}</text>` : nothing}`,
        )}
        ${this.points.map((p, i) => {
          const y = i * band + 6;
          const length = Math.abs(x(p.value) - x(0));
          const h = this.hover(i);
          return svg`<g class=${a >= 0 && a !== i ? 'dim' : ''} @mouseenter=${h.enter} @mouseleave=${h.leave}
              @click=${() => this.click(i)}>
            <rect class="hit" x="0" y=${i * band} width=${this._width} height=${band}></rect>
            <text x=${left - 8} y=${y + 14} text-anchor="end">${IrChart.shorten(p.label, Math.floor(labelWidth / 7))}</text>
            <path class="mark" d=${IrChart.bar(x(0), y, length, 20, p.value < 0)}></path>
            <text class="value" x=${p.value < 0 ? x(0) + 6 : x(p.value) + 6} y=${y + 14}>${this.format(p.value, true)}</text>
          </g>`;
        })}
        <line class="gridline" x1=${x(0)} x2=${x(0)} y1="0" y2=${height} style="stroke:var(--ink-2)"></line>
        ${this.valueTitle ? svg`<text x=${left + plot / 2} y=${height + 40} text-anchor="middle">${this.valueTitle}</text>` : nothing}
        ${this.labelTitle ? svg`<text transform="translate(12 ${height / 2}) rotate(-90)" text-anchor="middle">${this.labelTitle}</text>` : nothing}
      </svg>
      ${a >= 0 ? this.tooltip(x(Math.max(this.points[a].value, 0)) - 20, a * band + 4, this.points[a]) : nothing}`;
  }

  /** A bar with a rounded data end and a square base. */
  private static bar(x: number, y: number, length: number, thickness: number, negative: boolean): string {
    const r = Math.min(4, length);
    const s = negative ? -1 : 1;
    return `M${x} ${y}h${s * (length - r)}q${s * r} 0 ${s * r} ${Math.min(r, 4)}v${thickness - 2 * r}q0 ${r} ${-s * r} ${r}h${-s * (length - r)}z`;
  }

  private static column(x: number, y: number, width: number, height: number, negative: boolean): string {
    const r = Math.min(4, height, width / 2);
    const s = negative ? 1 : -1;
    return `M${x} ${y}v${s * (height - r)}q0 ${s * r} ${r} ${s * r}h${width - 2 * r}q${r} 0 ${r} ${-s * r}v${-s * (height - r)}z`;
  }

  /** Columns, lines and areas share their axes. */
  private columns() {
    const isBar = this.type === 'BAR';
    const n = this.points.length;
    const ticks = this.ticks();
    const left = 56 + (this.valueTitle ? 20 : 0);
    const longest = Math.max(...this.points.map((p) => p.label.length));
    const width = Math.max(this._width, isBar ? left + n * 28 + 16 : 0);
    const plot = width - left - 16;
    const band = plot / n;
    const slanted = longest * 7 > band - 8;
    const labelHeight = slanted ? Math.min(longest * 5 + 20, 110) : 24;
    const plotHeight = 300;
    const top = 20;
    const [low, high] = [ticks[0], ticks[ticks.length - 1]];
    const y = (v: number) => top + (1 - (v - low) / (high - low)) * plotHeight;
    const x = (i: number) => left + (i + 0.5) * band;
    const every = Math.ceil((slanted ? 18 : longest * 7 + 12) / band);
    const line = this.points.map((p, i) => `${i ? 'L' : 'M'}${x(i)} ${y(p.value)}`).join('');
    const bottom = top + plotHeight;
    const a = this._active;
    return html`<div class="scroll">
      <div style="position:relative;width:${width}px">
        <svg
          width=${width}
          height=${bottom + labelHeight + (this.labelTitle ? 24 : 4)}
          tabindex="0"
          role="img"
          aria-label=${this.summary()}
          @keydown=${(e: KeyboardEvent) => this.keydown(e, n)}
          @blur=${this.hover(-1).leave}
        >
          ${ticks.map(
            (t) => svg`<line class="gridline" x1=${left} x2=${width - 16} y1=${y(t)} y2=${y(t)}></line>
              <text x=${left - 8} y=${y(t) + 4} text-anchor="end">${this.format(t, true)}</text>`,
          )}
          ${this.type === 'AREA' ? svg`<path class="area" d="${line}L${x(n - 1)} ${y(0)}L${x(0)} ${y(0)}z"></path>` : nothing}
          ${isBar ? nothing : svg`<path class="line" d=${line}></path>`}
          ${this.points.map((p, i) => {
            const h = this.hover(i);
            const w = Math.min(24, band - 2);
            const label = IrChart.shorten(p.label, slanted ? 20 : 40);
            return svg`<g class=${isBar && a >= 0 && a !== i ? 'dim' : ''} @mouseenter=${h.enter} @mouseleave=${h.leave}
                @click=${() => this.click(i)}>
              <rect class="hit" x=${left + i * band} y=${top} width=${band} height=${plotHeight + labelHeight}></rect>
              ${
                isBar
                  ? svg`<path class="mark" d=${IrChart.column(x(i) - w / 2, y(0), w, Math.abs(y(p.value) - y(0)), p.value < 0)}></path>
                    ${band > 48 ? svg`<text class="value" x=${x(i)} y=${y(p.value) + (p.value < 0 ? 16 : -6)} text-anchor="middle">${this.format(p.value, true)}</text>` : nothing}`
                  : nothing
              }
              ${
                i % every
                  ? nothing
                  : slanted
                    ? svg`<text transform="translate(${x(i) + 4} ${bottom + 14}) rotate(-40)" text-anchor="end">${label}</text>`
                    : svg`<text x=${x(i)} y=${bottom + 18} text-anchor="middle">${label}</text>`
              }
            </g>`;
          })}
          <line class="gridline" x1=${left} x2=${width - 16} y1=${y(0)} y2=${y(0)} style="stroke:var(--ink-2)"></line>
          ${
            !isBar && a >= 0
              ? svg`<line class="cross" x1=${x(a)} x2=${x(a)} y1=${top} y2=${bottom}></line>
                <circle class="dot" cx=${x(a)} cy=${y(this.points[a].value)} r="5"></circle>`
              : nothing
          }
          ${!isBar && n === 1 ? svg`<circle class="dot" cx=${x(0)} cy=${y(this.points[0].value)} r="5"></circle>` : nothing}
          ${this.labelTitle ? svg`<text x=${left + plot / 2} y=${bottom + labelHeight + 16} text-anchor="middle">${this.labelTitle}</text>` : nothing}
          ${this.valueTitle ? svg`<text transform="translate(12 ${top + plotHeight / 2}) rotate(-90)" text-anchor="middle">${this.valueTitle}</text>` : nothing}
        </svg>
        ${a >= 0 ? this.tooltip(x(a), y(this.points[a].value), this.points[a]) : nothing}
      </div>
    </div>`;
  }

  private pie() {
    // A pie can only show positive parts of a whole.
    const parts = this.points.map((p, index) => ({ ...p, index })).filter((p) => p.value > 0);
    const ranked = [...parts].sort((p, q) => q.value - p.value);
    const total = parts.reduce((sum, p) => sum + p.value, 0);
    const slices = ranked.slice(0, ranked.length > MAX_SLICES ? MAX_SLICES - 1 : MAX_SLICES);
    const rest = ranked.slice(slices.length);
    if (rest.length) {
      slices.push({ label: `${this.otherText} (${rest.length})`, value: rest.reduce((s, p) => s + p.value, 0), index: -1 });
    }
    const color = (i: number) => `var(--s${slices[i].index < 0 ? 8 : i + 1})`;
    const share = (v: number) =>
      this.localize(v / total, { style: 'percent', maximumFractionDigits: 1 });
    const r = 130;
    let angle = -Math.PI / 2;
    const at = (t: number) => `${r + r * Math.cos(t)} ${r + r * Math.sin(t)}`;
    return html`<div class="pie">
      <svg width=${2 * r} height=${2 * r} role="img" aria-label=${this.summary()}>
        ${slices.map((s, i) => {
          const from = angle;
          angle += (s.value / total) * 2 * Math.PI;
          const d =
            slices.length === 1
              ? `M${r} 0A${r} ${r} 0 1 1 ${r - 0.01} 0z`
              : `M${r} ${r}L${at(from)}A${r} ${r} 0 ${angle - from > Math.PI ? 1 : 0} 1 ${at(angle)}z`;
          return svg`<path class="slice" d=${d} style="fill:${color(i)}" @click=${() => this.click(s.index)}>
            <title>${s.label}: ${this.format(s.value)} (${share(s.value)})</title></path>`;
        })}
      </svg>
      <ul>
        ${slices.map(
          (s, i) =>
            html`<li><i style="background:${color(i)}"></i><span>${s.label}</span><span>${this.format(s.value)}</span
              ><span>${share(s.value)}</span></li>`,
        )}
      </ul>
    </div>`;
  }
}

customElements.define('ir-chart', IrChart);
