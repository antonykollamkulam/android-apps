"""Build the Polgár/Steps mate megaset: themed pages of 12 from the Lichess CC0 puzzle DB.
Output: app/src/main/assets/content/mates.json
Run with the venv python:  ../venv/bin/python tools/build_mates.py /workspace/dl/puzzles.csv.zst
"""
import sys, io, csv, json, collections, zstandard, chess, os

SRC = sys.argv[1] if len(sys.argv) > 1 else '/workspace/dl/puzzles.csv.zst'
OUT = os.path.join(os.path.dirname(__file__), '..', 'app/src/main/assets/content/mates.json')
PAGE = 12
# kind -> (max rating, {theme: number of puzzles}) ; themes are ordered as served
PLAN = {
    'm1': (1250, {'kiss': 120, 'backrank': 120, 'rook': 120, 'queen': 120, 'knight': 96, 'bishop': 72, 'smothered': 36, 'pawn': 24}),
    'm2': (1500, {'m2check': 168, 'm2backrank': 96, 'm2sac': 120, 'm2quiet': 96}),
    'm3': (1700, {'m3check': 96, 'm3sac': 72, 'm3mixed': 48}),
}
CORE = {'m1': ['kiss', 'backrank', 'rook', 'queen', 'knight', 'bishop'], 'm2': ['m2check', 'm2backrank', 'm2sac', 'm2quiet'], 'm3': ['m3check', 'm3sac']}
CORE_PAGES = {'m1': 1, 'm2': 2, 'm3': 1}  # pages per core theme that the gate requires
TITLES = {
    'kiss': ('Queen Kiss', '♛', 'The queen mates right next to the king, with a friend guarding her.'),
    'backrank': ('Back-Rank Mate', '🧱', "The king is stuck behind his own pawns. Mate on the back row!"),
    'rook': ('Rook Mates', '🏰', 'The rook gives the final check.'),
    'queen': ('Queen Mates', '👑', 'The queen gives checkmate.'),
    'knight': ('Knight Mates', '🐴', 'The jumpy knight gives checkmate.'),
    'bishop': ('Bishop Mates', '⛪', 'The bishop gives checkmate from far away.'),
    'smothered': ('Smothered Mate', '🛏️', 'The king is boxed in by his own pieces and the knight mates!'),
    'pawn': ('Pawn Mates', '♟️', 'Even a little pawn can give checkmate!'),
    'm2check': ('Mate in 2: Check, Check!', '⚡', 'Two checks in a row, then mate.'),
    'm2backrank': ('Mate in 2: Back Rank', '🧱', 'Clear the way, then mate on the back row.'),
    'm2sac': ('Mate in 2: Sacrifice!', '🎁', 'Give a piece away, then mate.'),
    'm2quiet': ('Mate in 2: Sneaky Move', '🤫', 'A quiet move first, then mate.'),
    'm3check': ('Mate in 3: Keep Checking', '⚡', 'Check, check, mate!'),
    'm3sac': ('Mate in 3: Big Sacrifice', '🎁', 'Give something away and mate in three.'),
    'm3mixed': ('Mate in 3: Mixed', '🌈', 'Three-move mates of every kind.'),
}

def classify(kind, fen, moves, themes):
    b = chess.Board(fen)
    mv = [chess.Move.from_uci(m) for m in moves]
    for m in mv[:-1]:
        b.push(m)
    last = mv[-1]
    piece = b.piece_at(last.from_square)
    cap = b.is_capture(last)
    if last.promotion: ptype = last.promotion
    else: ptype = piece.piece_type
    b.push(last)
    if not b.is_checkmate():
        return None
    kingsq = b.king(b.turn)
    if kind == 'm1':
        if 'smotheredMate' in themes: return 'smothered'
        if 'backRankMate' in themes: return 'backrank'
        if ptype == chess.QUEEN:
            return 'kiss' if chess.square_distance(last.to_square, kingsq) == 1 else 'queen'
        return {chess.ROOK: 'rook', chess.KNIGHT: 'knight', chess.BISHOP: 'bishop', chess.PAWN: 'pawn'}.get(ptype)
    # multi-move: inspect the kid's moves (odd indices)
    b2 = chess.Board(fen); b2.push(mv[0])
    kid = []
    for i, m in enumerate(mv[1:]):
        if i % 2 == 0:
            kid.append((b2.gives_check(m), b2.is_capture(m)))
        b2.push(m)
    allcheck = all(c for c, _ in kid)
    sac = 'sacrifice' in themes
    if kind == 'm2':
        if 'backRankMate' in themes: return 'm2backrank'
        if sac: return 'm2sac'
        if allcheck: return 'm2check'
        if not kid[0][0] and not kid[0][1]: return 'm2quiet'
        return None
    if sac: return 'm3sac'
    if allcheck: return 'm3check'
    return 'm3mixed'

def main():
    need = {(k, t): n for k, (_, ts) in PLAN.items() for t, n in ts.items()}
    got = collections.defaultdict(list)
    tag = {'mateIn1': 'm1', 'mateIn2': 'm2', 'mateIn3': 'm3'}
    with open(SRC, 'rb') as fh:
        r = io.TextIOWrapper(zstandard.ZstdDecompressor().stream_reader(fh), encoding='utf-8')
        for row in csv.DictReader(r):
            th = row['Themes'].split()
            kind = next((tag[t] for t in th if t in tag), None)
            if not kind: continue
            try:
                rating = int(row['Rating']); pop = int(row['Popularity']); plays = int(row['NbPlays']); rd = int(row['RatingDeviation'])
            except ValueError:
                continue
            if rating > PLAN[kind][0] or pop < 80 or plays < 300 or rd > 100: continue
            moves = row['Moves'].split()
            try: t = classify(kind, row['FEN'], moves, th)
            except Exception: continue
            if not t or len(got[(kind, t)]) >= need[(kind, t)] * 3: continue  # oversample, then keep the easiest
            got[(kind, t)].append(dict(id=row['PuzzleId'], fen=row['FEN'], moves=row['Moves'], rating=rating, themes=th))
            if all(len(got[k]) >= n * 3 for k, n in need.items()): break
    pages = []
    for kind, (_, ts) in PLAN.items():
        for t, n in ts.items():
            ps = sorted(got[(kind, t)], key=lambda p: p['rating'])
            # spread: take evenly from easiest 2n so pages climb gently
            pool = ps[:max(n * 2, 1)]
            step = max(1, len(pool) // max(n, 1))
            chosen = sorted(pool[::step][:n], key=lambda p: p['rating'])
            chosen = chosen[: len(chosen) // PAGE * PAGE]
            title, emoji, say = TITLES[t]
            for i in range(0, len(chosen), PAGE):
                no = i // PAGE + 1
                pages.append(dict(id=f'{kind}-{t}-{no}', kind=kind, theme=t, page=no, title=title, emoji=emoji, say=say,
                                  core=t in CORE[kind] and no <= CORE_PAGES[kind], puzzles=[
                                      dict(id=p['id'], fen=p['fen'], moves=p['moves'], rating=p['rating'], theme=t, themes=p['themes']) for p in chosen[i:i + PAGE]]))
    counts = collections.Counter(p['kind'] for p in pages)
    print('pages', counts, 'puzzles', {k: v * PAGE for k, v in counts.items()}, 'core', sum(p['core'] for p in pages))
    for k, v in got.items(): print(k, len(v))
    json.dump(dict(version=1, source='Lichess puzzle database (CC0)', pageSize=PAGE, masteryRight=11, masteryDays=2, pages=pages),
              open(OUT, 'w'), separators=(',', ':'))

main()
