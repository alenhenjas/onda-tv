"""Renders the charts used in the docs from measured data (docs/data/*.json)."""
import json, os, matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
from matplotlib import font_manager as fm

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, 'docs', 'images')
D = json.load(open(os.path.join(ROOT, 'docs', 'data', 'measurements.json')))

for f in fm.findSystemFonts():
    if 'Inter' in f and f.endswith('.otf'): fm.fontManager.addfont(f)
BG, PANEL, TXT, TXT2, GRID = '#0b0f1e', '#121830', '#efefef', '#9c9c9c', '#2a3150'
S1, S2, S3 = '#338ced', '#e76624', '#00a888'   # validated dark slots 1-3
plt.rcParams.update({'font.family': 'Inter', 'font.size': 12, 'text.color': TXT, 'axes.labelcolor': TXT2,
                     'xtick.color': TXT2, 'ytick.color': TXT2, 'axes.edgecolor': GRID, 'figure.facecolor': BG,
                     'axes.facecolor': BG, 'savefig.facecolor': BG})

def finish(fig, ax, title, sub, name):
    fig.text(0.04, 0.95, title, fontsize=17, fontweight='bold', va='top')
    fig.text(0.04, 0.885, sub, fontsize=11, color=TXT2, va='top')
    for s in ['top', 'right']: ax.spines[s].set_visible(False)
    ax.grid(axis='y', color=GRID, linewidth=0.8); ax.set_axisbelow(True)
    fig.savefig(os.path.join(OUT, name), dpi=160)
    plt.close(fig)

# 1) home frame time per optimisation step (real gfxinfo data from the TV)
fp = D['home_frame_time']
labels = [s['label'] for s in fp]; med = [s['p50'] for s in fp]; p90 = [s['p90'] for s in fp]
fig, ax = plt.subplots(figsize=(9, 5)); fig.subplots_adjust(top=0.78, bottom=0.2, left=0.08, right=0.97)
x = range(len(labels)); w = 0.36
b1 = ax.bar([i - w/2 - 0.01 for i in x], med, w, color=S1, label='Median (p50)')
b2 = ax.bar([i + w/2 + 0.01 for i in x], p90, w, color=S2, label='90th percentile')
for bars in (b1, b2):
    for b in bars: ax.text(b.get_x() + b.get_width()/2, b.get_height() + 1.2, f'{b.get_height():.0f}', ha='center', fontsize=11, color=TXT)
ax.axhline(16.7, color=S3, linewidth=2, linestyle=(0, (4, 3)), label='60 fps budget (16.7 ms)')
ax.set_xticks(list(x)); ax.set_xticklabels(labels, fontsize=10.5); ax.set_ylabel('Frame time (ms) · lower is better')
ax.legend(frameon=False, loc='upper left', bbox_to_anchor=(0, 1.02), ncol=3, fontsize=10.5)
finish(fig, ax, 'Home screen frame time on the TCL 50Q7C', 'dumpsys gfxinfo, 10 D-pad moves per run · Android 14, MediaTek MT5896', 'chart_frame_time.png')

# 2) cursor velocity profile (formula used in MainActivity)
import numpy as np
t = np.linspace(0, 1.2, 300); v = np.where(t < 0.25, 140, np.minimum(1200, 140 + (t - 0.25) * 1800))
t_old = np.linspace(0, 1.2, 300); v_old = np.minimum(1500, 260 + 2400 * t_old)
fig, ax = plt.subplots(figsize=(9, 4.6)); fig.subplots_adjust(top=0.76, bottom=0.15, left=0.1, right=0.97)
ax.plot(t_old * 1000, v_old, color=S2, linewidth=1.6, linestyle=(0, (4, 3)), label='1.0.0')
ax.plot(t * 1000, v, color=S1, linewidth=2.4, label='1.0.1')
ax.legend(frameon=False, loc='lower right')
ax.fill_between(t * 1000, 0, v, color=S1, alpha=0.12)
ax.annotate('0.25 s at 140 dp/s\nfor pixel-precise taps', xy=(120, 140), xytext=(160, 520), color=TXT2, fontsize=10, arrowprops=dict(arrowstyle='-', color=TXT2))
ax.annotate('caps at 1200 dp/s\n(full width in ~1.3 s)', xy=(840, 1200), xytext=(820, 760), color=TXT2, fontsize=10, arrowprops=dict(arrowstyle='-', color=TXT2))
ax.set_xlabel('Time the arrow key is held (ms)'); ax.set_ylabel('Cursor speed (dp/s)'); ax.set_ylim(0, 1650)
finish(fig, ax, 'Cursor acceleration curve', '1.0.1 starts slower and every new key press restarts the precise phase', 'chart_cursor_speed.png')

# 3) APK composition (unzip -l of the release APK)
ap = D['apk_composition']
names = [a['name'] for a in ap][::-1]; kb = [a['bytes'] / 1024 for a in ap][::-1]
fig, ax = plt.subplots(figsize=(9, 4.8)); fig.subplots_adjust(top=0.78, bottom=0.12, left=0.33, right=0.95)
bars = ax.barh(names, kb, color=S1, height=0.6)
for b in bars: ax.text(b.get_width() + 60, b.get_y() + b.get_height()/2, f'{b.get_width():,.0f} KB', va='center', fontsize=10.5, color=TXT)
ax.set_xlabel('Uncompressed size (KB)'); ax.grid(axis='x', color=GRID); ax.grid(axis='y', visible=False)
ax.set_xlim(0, max(kb) * 1.18)
finish(fig, ax, 'What is inside the APK', 'The blocklist is the largest asset: 258k domains, loaded off the UI thread at startup', 'chart_apk.png')

# 4) blocking layers (rule counts)
bl = D['blocking_layers']
fig, ax = plt.subplots(figsize=(9, 4.6)); fig.subplots_adjust(top=0.76, bottom=0.12, left=0.36, right=0.95)
names = [b['name'] for b in bl][::-1]; vals = [b['count'] for b in bl][::-1]
bars = ax.barh(names, vals, color=S3, height=0.6)
ax.set_xscale('log'); ax.set_xlabel('Number of rules (log scale)')
for b in bars: ax.text(b.get_width() * 1.15, b.get_y() + b.get_height()/2, f'{int(b.get_width()):,}', va='center', fontsize=10.5, color=TXT)
ax.set_xlim(500, max(vals) * 6); ax.grid(axis='x', color=GRID); ax.grid(axis='y', visible=False)
finish(fig, ax, 'Content-blocking engine: rule layers', 'Built at compile time by tools/build_filters.py from public, maintained lists', 'chart_blocking.png')

# 5) onda tv: settings redraw, slow frames before/after the rewrite
ot = D['ondatv_settings']; a, b = ot['recording']; nr = ot['no_recording_1_3_0']
fig, (ax, ax2) = plt.subplots(1, 2, figsize=(11, 5), gridspec_kw={'width_ratios': [1.15, 1]}); fig.subplots_adjust(top=0.72, bottom=0.12, left=0.07, right=0.97, wspace=0.2)
for i, (m, c, l) in enumerate([(a, S2, '1.2.0'), (b, S1, '1.3.0')]):
    bs = ax.bar([k + (i - .5) * .38 for k in range(2)], [m['p90'], m['p99']], .36, color=c, label=l)
    for r in bs: ax.text(r.get_x() + r.get_width()/2, r.get_height() + 3, f'{r.get_height():.0f}', ha='center', fontsize=11, color=TXT)
ax.set_xticks([0, 1]); ax.set_xticklabels(['90th percentile', '99th percentile']); ax.set_ylabel('Frame time (ms) · lower is better'); ax.set_ylim(0, 175)
ax.set_title('Slow frames, screen recorder running', loc='left', fontsize=12, color=TXT2); ax.legend(frameon=False, loc='upper left', ncol=2)
ks = ['p50', 'p90', 'p95', 'p99']; bs = ax2.bar(ks, [nr[k] for k in ks], .55, color=S1)
for r in bs: ax2.text(r.get_x() + r.get_width()/2, r.get_height() + 1, f'{r.get_height():.0f}', ha='center', fontsize=11, color=TXT)
ax2.axhline(16.7, color=S3, linewidth=2, linestyle=(0, (4, 3))); ax2.text(-0.42, 18.4, '60 fps budget', ha='left', color=S3, fontsize=10); ax2.set_ylim(0, 58)
ax2.set_title('1.3.0 in normal use, no recorder', loc='left', fontsize=12, color=TXT2)
for s in ['top', 'right']: ax2.spines[s].set_visible(False)
ax2.grid(axis='y', color=GRID, linewidth=0.8); ax2.set_axisbelow(True)
finish(fig, ax, 'ONDA TV: redrawing the settings', 'dumpsys gfxinfo while scrolling and opening pages on the TCL 50Q7C', 'chart_ondatv_settings.png')
print('ok')
