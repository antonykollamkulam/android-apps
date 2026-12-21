#!/usr/bin/env python3
"""Pre-renders the app's spoken lines with Piper (the "Amy" voice) into app/src/main/assets/voice/<key>.webm.

Input: app/build/voice_lines.tsv (key<TAB>text), written by the unit test VoiceLinesTest
(./gradlew :app:testDebugUnitTest --tests com.example.VoiceLinesTest). Keys are sha1(normalised text)[:16], matching VoiceKey.
Clips are Opus 20 kbps mono in WebM (Matroska), which MediaPlayer plays from Android 5.0. Existing clips are kept;
clips whose line no longer exists are deleted. Lines with no clip use the tablet's text-to-speech at runtime.
"""
import json, os, subprocess, sys, tempfile, concurrent.futures as cf
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PIPER = os.environ.get('PIPER', '/workspace/dl/piper/piper')
MODEL = os.environ.get('PIPER_MODEL', '/workspace/dl/amy.onnx')
OUT = os.path.join(ROOT, 'app/src/main/assets/voice')
LINES = os.path.join(ROOT, 'app/build/voice_lines.tsv')
BUDGET_MB = float(os.environ.get('VOICE_BUDGET_MB', '30'))

def main():
    os.makedirs(OUT, exist_ok=True)
    lines = {}
    for row in open(LINES, encoding='utf-8'):
        row = row.rstrip('\n')
        if '\t' in row: k, t = row.split('\t', 1); lines[k] = t
    for f in os.listdir(OUT):
        if f.endswith('.webm') and f[:-5] not in lines: os.remove(os.path.join(OUT, f))
    todo = [(k, t) for k, t in lines.items() if not os.path.exists(os.path.join(OUT, k + '.webm'))]
    print(f'{len(lines)} lines, {len(todo)} to render', flush=True)
    tmp = tempfile.mkdtemp(prefix='voice')
    env = dict(os.environ, LD_LIBRARY_PATH=os.path.dirname(PIPER))
    # Piper in batches (one model load per batch)
    B = 50
    def render(batch):
        payload = ''.join(json.dumps({'text': t, 'output_file': os.path.join(tmp, k + '.wav')}) + '\n' for k, t in batch)
        subprocess.run([PIPER, '-m', MODEL, '--json-input', '-q', '--length_scale', '1.05', '--sentence_silence', '0.15'],
                       input=payload.encode(), env=env, check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        for k, _ in batch:
            w = os.path.join(tmp, k + '.wav')
            subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', w, '-ac', '1', '-c:a', 'libopus', '-b:a', '20k',
                            '-application', 'voip', '-f', 'webm', os.path.join(OUT, k + '.webm')], check=True)
            os.remove(w)
        return len(batch)
    done = 0
    with cf.ThreadPoolExecutor(max_workers=max(1, (os.cpu_count() or 2) // 2)) as ex:
        for n in ex.map(render, [todo[i:i + B] for i in range(0, len(todo), B)]):
            done += n; print(f'  {done}/{len(todo)}', flush=True)
    size = sum(os.path.getsize(os.path.join(OUT, f)) for f in os.listdir(OUT)) / 1e6
    print(f'VOICE_DONE {len(os.listdir(OUT))} clips, {size:.1f} MB', flush=True)
    if size > BUDGET_MB: print(f'WARNING: voice clips exceed {BUDGET_MB} MB budget', flush=True); sys.exit(2)

if __name__ == '__main__': main()
