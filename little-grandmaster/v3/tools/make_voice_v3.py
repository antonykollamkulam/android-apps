#!/usr/bin/env python3
"""v3.0 voice: re-records every spoken line with Kokoro (free, local; voice af_heart) as a warm, human-sounding coach.

Same input and keys as tools/make_voice.py (app/build/voice_lines.tsv from VoiceLinesTest; key = sha1(normalised text)[:16]),
so the app finds each clip by the exact same file name. What is new is *how* a line is spoken:
  * a few natural fillers ("Aah…", "Hmm…", "Ooh!", "Okay, so…") picked by the kind of line, seeded by the key so a
    re-run gives the same take; short UI words and praise stay crisp;
  * each sentence rendered on its own and joined with varied, breathing-room pauses (longer after a filler);
  * slight per-sentence pace changes (questions a touch slower, cheers a touch faster) for livelier intonation;
  * chess notation spoken the way a coach says it (Nf3 -> "knight f3", O-O -> "castle short").
The displayed text never changes (the filler is only in the audio), so keys are unchanged. Nothing is deleted: the
v2 clips are backed up in v3-build/voice_backup_v2 and this script only writes <key>.webm files.
Usage: make_voice_v3.py [--only key1,key2] [--out DIR] [--workers N]
"""
import os, re, sys, hashlib, random, subprocess, tempfile, concurrent.futures as cf
import numpy as np
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
LINES = os.path.join(ROOT, 'app/build/voice_lines.tsv')
MODEL = '/workspace/tts/kokoro-v1.0.onnx'; VOICES = '/workspace/tts/voices-v1.0.bin'
VOICE = 'af_heart'; SR = 24000

PIECE = {'K': 'king', 'Q': 'queen', 'R': 'rook', 'B': 'bishop', 'N': 'knight'}
def speakable(t):
    t = t.replace('O-O-O', 'castle long').replace('0-0-0', 'castle long').replace('O-O', 'castle short').replace('0-0', 'castle short')
    def san(m):
        p, x, sq, chk = m.group(1), m.group(2), m.group(3), m.group(4)
        s = PIECE[p] + (' takes ' if x else ' ') + sq
        return s + (' checkmate' if chk == '#' else ' check' if chk == '+' else '')
    t = re.sub(r'\b([KQRBN])(x?)([a-h][1-8])([+#]?)', san, t)
    t = re.sub(r'\b([a-h])x([a-h][1-8])', r'\1 takes \2', t)
    t = t.replace('…', '...').replace(' vs ', ' versus ').replace('&', 'and')
    return t

PRAISE_PRE = ['Ooh! ', 'Wow! ', 'Yay! ', 'Oh, ', '']
OOPS_PRE = ['Aww, ', 'Ahh, ', 'Oh! ', 'Hmm, ']
THINK_PRE = ["Hmm, let's see... ", 'Okay, so... ', "Ah, let's see... ", 'Hmm, okay... ', 'Ooh, ']
TALK_PRE = ['Aah, okay... ', 'Ah, so... ', 'Okay! ', 'So, ', 'Now, ', 'Ooh, ', '', '', '']
def humanise(key, text):
    """Returns the list of (sentence, speed, pause_after_seconds) for one line."""
    rnd = random.Random(int(key, 16))
    t = speakable(text.strip())
    words = len(t.split())
    low = t.lower()
    pre = ''
    if words >= 4:
        if re.match(r"^(oh|uh-oh|aww|ahh|ooh|wow|yay|hmm|okay|so\b|aah|hooray|whoa)", low): pre = ''
        elif re.match(r"^(oops|almost|good try|not quite|hmm|so close|oh no|uh-oh|not that)", low): pre = rnd.choice(['Aww, ', 'Ahh, ', 'Oh, '])
        elif re.match(r"^(great|super|amazing|brilliant|wow|fantastic|perfect|yes|you got|you found|you did|well done|you're a star|that's it|you passed|you won|you finished|puzzle solved|lesson complete|challenge complete|page mastered|checkmate!)", low):
            pre = rnd.choice(PRAISE_PRE[:3] + ['', ''])
        elif '?' in t or re.match(r"^(look|find|can you|which|where|what|try|tap|here's a clue|think|before you move)", low): pre = rnd.choice(THINK_PRE)
        elif words >= 8: pre = rnd.choice(TALK_PRE)
        if pre and low.startswith(pre.strip(' .,!').lower()): pre = ''
    sents = [s for s in re.split(r'(?<=[.!?])\s+', t) if s.strip()]
    out = []
    if pre:
        filler = pre.rstrip()
        # a filler is a short phrase ("Aah, okay...") said on its own, then a thinking pause; bare "Aah..." alone
        # comes out as an unclear vowel, so every standalone filler carries a word after it
        if filler.endswith('...'): out.append((filler, 0.9, rnd.uniform(0.3, 0.48)))
        else:   # short interjections stay glued to the sentence, just with a comma breath
            first = sents[0]
            w0 = first.split(' ', 1)[0]
            if w0 in ('Pieces', 'The', 'A', 'An', 'This', 'That', 'Your', 'You', 'At', 'By', 'In', 'It', 'Its', 'Now', 'Pieces', 'Black', 'White', 'Move', 'Look', 'Find', 'Can', 'What', 'Which', 'Where', 'Try', 'Tap', 'Think'):
                first = first[0].lower() + first[1:]
            sents[0] = pre + first
    for i, s in enumerate(sents):
        sp = 0.93 if s.endswith('?') else 1.0 if s.endswith('!') and len(s.split()) <= 5 else rnd.uniform(0.92, 0.97)
        gap = 0 if i == len(sents) - 1 else rnd.uniform(0.28, 0.5) if not s.endswith('?') else rnd.uniform(0.45, 0.65)
        out.append((s, sp, gap))
    return out

_k = None
def _init():
    global _k
    os.environ.setdefault('OMP_NUM_THREADS', '2')
    from kokoro_onnx import Kokoro
    _k = Kokoro(MODEL, VOICES)

def render(job):
    key, text, outdir = job
    parts = []
    for s, sp, gap in humanise(key, text):
        a, sr = _k.create(s, voice=VOICE, speed=sp, lang='en-us', sentence_pause=0.3, clause_pause=0.14)
        assert sr == SR
        parts.append(a.astype(np.float32)); parts.append(np.zeros(int(gap * SR), np.float32))
    a = np.concatenate([np.zeros(int(0.06 * SR), np.float32)] + parts + [np.zeros(int(0.12 * SR), np.float32)])
    peak = float(np.max(np.abs(a))) or 1.0
    a = a * (0.84 / peak)   # -1.5 dBFS, never clips
    fd, wav = tempfile.mkstemp(suffix='.wav'); os.close(fd)
    import soundfile as sf
    sf.write(wav, a, SR, subtype='PCM_16')
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', wav, '-ac', '1', '-c:a', 'libopus', '-b:a', '20k', '-application', 'voip', '-f', 'webm',
                    os.path.join(outdir, key + '.webm')], check=True)
    os.remove(wav)
    return key, len(a) / SR

def main():
    args = sys.argv[1:]
    outdir = os.path.join(ROOT, 'app/src/main/assets/voice')
    only = None; workers = 4
    if '--out' in args: outdir = args[args.index('--out') + 1]
    if '--only' in args: only = set(args[args.index('--only') + 1].split(','))
    if '--workers' in args: workers = int(args[args.index('--workers') + 1])
    if '--preview' in args:
        for row in open(LINES, encoding='utf-8'):
            k, t = row.rstrip('\n').split('\t', 1)
            if only is None or k in only: print(k, '|', ' ⟶ '.join(f'{s} [{sp:.2f}, {g:.2f}s]' for s, sp, g in humanise(k, t)))
        return
    os.makedirs(outdir, exist_ok=True)
    jobs = []
    for row in open(LINES, encoding='utf-8'):
        row = row.rstrip('\n')
        if '\t' not in row: continue
        k, t = row.split('\t', 1)
        if only is None or k in only: jobs.append((k, t, outdir))
    print(f'{len(jobs)} lines -> {outdir}', flush=True)
    done = 0; total = 0.0
    with cf.ProcessPoolExecutor(max_workers=workers, initializer=_init) as ex:
        for k, d in ex.map(render, jobs, chunksize=4):
            done += 1; total += d
            if done % 50 == 0: print(f'  {done}/{len(jobs)}  {total/60:.1f} min audio', flush=True)
    print(f'VOICE_V3_DONE {done} clips, {total/60:.1f} min audio', flush=True)

if __name__ == '__main__': main()
