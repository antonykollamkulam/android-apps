#!/usr/bin/env python3
"""QA for the v3 voice: duration/peak of every clip, and a faster-whisper transcription spot-check of a sample.
Usage: voice_qa_v3.py VOICE_DIR [N_WHISPER] [report.tsv]"""
import os, sys, re, json, random, subprocess, difflib
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
d = sys.argv[1]; n = int(sys.argv[2]) if len(sys.argv) > 2 else 30
lines = dict(r.rstrip('\n').split('\t', 1) for r in open(os.path.join(ROOT, 'app/build/voice_lines.tsv'), encoding='utf-8') if '\t' in r)
def probe(f):
    dur = float(subprocess.run(['ffprobe', '-v', 'error', '-show_entries', 'format=duration', '-of', 'csv=p=0', f], capture_output=True, text=True).stdout.strip() or 0)
    vd = subprocess.run(['ffmpeg', '-hide_banner', '-i', f, '-af', 'volumedetect', '-f', 'null', '-'], capture_output=True, text=True).stderr
    mx = re.search(r'max_volume: (-?[\d.]+)', vd); return dur, float(mx.group(1)) if mx else 0.0
keys = [k for k in lines if os.path.exists(os.path.join(d, k + '.webm'))]
missing = [k for k in lines if k not in keys]
stats = {}
for k in keys: stats[k] = probe(os.path.join(d, k + '.webm'))
durs = [v[0] for v in stats.values()]; peaks = [v[1] for v in stats.values()]
clipped = [k for k, v in stats.items() if v[1] >= -0.1]
short = [k for k, v in stats.items() if v[0] < 0.4]
# a clip much longer than its text suggests may be garbled
long_ = [k for k, v in stats.items() if v[0] > 1.2 + 0.75 * len(lines[k].split())]
print(json.dumps({'clips': len(keys), 'missing': len(missing), 'total_min': round(sum(durs) / 60, 1), 'max_s': round(max(durs), 1),
                  'peak_max_db': max(peaks), 'clipped': clipped, 'too_short': short, 'suspiciously_long': long_[:20]}, indent=1))
from faster_whisper import WhisperModel
m = WhisperModel('base.en', device='cpu', compute_type='int8')
norm = lambda s: re.sub(r'[^a-z0-9 ]', '', s.lower().replace('-', ' '))
random.seed(7); scores = []
for k in random.sample(keys, min(n, len(keys))):
    import numpy as np
    pcm = subprocess.run(['ffmpeg', '-v', 'error', '-i', os.path.join(d, k + '.webm'), '-ac', '1', '-ar', '16000', '-f', 'f32le', '-'], capture_output=True).stdout
    segs, _ = m.transcribe(np.frombuffer(pcm, np.float32), beam_size=1)
    heard = ' '.join(s.text for s in segs).strip()
    r = difflib.SequenceMatcher(None, norm(lines[k]).split(), norm(heard).split()).ratio(); scores.append(r)
    print(f'{r:.2f}\t{k}\tTEXT: {lines[k]}\n\tHEARD: {heard}')
print('WHISPER_MEAN', round(sum(scores) / len(scores), 3), 'below_0.6:', sum(s < 0.6 for s in scores))
