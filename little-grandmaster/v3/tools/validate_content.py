"""Validates every bundled chess fact: lessons, puzzles, challenges and the GM library.
python-chess for rules; Stockfish (STOCKFISH env or default path) for soundness. Exit code 1 on any error."""
import chess, chess.pgn, chess.engine, json, os, sys, io
ROOT=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
A=os.path.join(ROOT,'app/src/main/assets')
SF=os.environ.get('STOCKFISH','/opt/tools/sf/stockfish/stockfish-linux-x86-64-universal')
QUICK='--quick' in sys.argv
errors=[]; warns=[]; checked=dict(lessons=0,steps=0,puzzles=0,challenges=0,gm_games=0,gm_stops=0)
def err(where,msg): errors.append(f"{where}: {msg}")
def warn(where,msg): warns.append(f"{where}: {msg}")
FULLGM='--no-gm-engine' not in sys.argv
GM_REJECT={}
eng=chess.engine.SimpleEngine.popen_uci(SF) if not QUICK else None
def ev(b,depth=14,move=None):
    if eng is None: return None
    kw=dict(root_moves=[move]) if move else {}
    i=eng.analyse(b,chess.engine.Limit(depth=depth),**kw)
    return i['score'].pov(b.turn)
def valid(where,fen,free=False):
    try: b=chess.Board(fen)
    except Exception as e: err(where,f"bad FEN {fen}: {e}"); return None
    if not free and not b.is_valid(): err(where,f"illegal position {fen}: {b.status()!r}"); return None
    return b

# ---- lessons ----
L=json.load(open(os.path.join(A,'content/lessons.json')))
ids={l['id'] for l in L['lessons']}
for u in L['units']:
    for lid in u['lessons']:
        if lid not in ids: err(u['id'],f"unknown lesson {lid}")
for les in L['lessons']:
    checked['lessons']+=1
    if les['kind']=='mastery' and not any(s['type'] in ('move','quiz','stars','tap','playout','game') for s in les['steps']): err(les['id'],'mastery without tasks')
    for i,s in enumerate(les['steps']):
        checked['steps']+=1; w=f"{les['id']}#{i}"
        if not s.get('say'): err(w,'missing say')
        if len(s.get('say','').split('. '))>3: warns.append(f"{w}: more than 3 sentences")
        t=s['type']; fen=s.get('fen')
        if t in('talk','demo'):
            b=valid(w,fen,free=True) if fen else None
            if b and t=='demo':
                for m in s['moves']:
                    mv=chess.Move.from_uci(m)
                    if b.is_valid() and mv not in b.legal_moves: err(w,f"demo move {m} illegal")
                    b.push(mv)
        elif t=='stars':
            b=valid(w,fen,free=True)
            if b and not b.piece_at(chess.parse_square(s['hero'])): err(w,'no hero piece')
            if any(b.piece_at(chess.parse_square(x)) for x in s['stars']): err(w,'star on occupied square')
        elif t=='tap':
            valid(w,fen,free=True)
            if not s['answer']: err(w,'empty tap answer')
        elif t=='move':
            b=valid(w,fen)
            if not b: continue
            acc=[chess.Move.from_uci(m) for m in s['accept']]
            for m in acc:
                if m not in b.legal_moves: err(w,f"accepted move {m} illegal")
            if s['goal']=='mate':
                allm=[m for m in b.legal_moves if (b.push(m) or True) and (b.is_checkmate() or b.pop() and False) and (b.pop() or True)]
                for m in acc:
                    b.push(m); ok=b.is_checkmate(); b.pop()
                    if not ok: err(w,f"{m} is not mate")
                if set(allm)!=set(acc): err(w,f"mate list mismatch {allm} vs {acc}")
            if eng and s['goal'] in('capture','safe','check','to','uci','gm','promote','castle','ep'):
                best=ev(b)
                for m in acc:
                    sc=ev(b,move=m)
                    # accepted move must not be a blunder relative to the best move (kid-level tolerance)
                    if best.score(mate_score=10000)-sc.score(mate_score=10000) > (150 if s['goal']!='gm' else 60) and sc.score(mate_score=10000) < -100:
                        err(w,f"accepted {m} loses too much: best {best} vs {sc}")
        elif t=='line':
            b=valid(w,fen)
            for m in s['moves']:
                mv=chess.Move.from_uci(m)
                if mv not in b.legal_moves: err(w,f"line move {m} illegal"); break
                b.push(mv)
        elif t=='quiz':
            if not (0<=s['answer']<len(s['options'])): err(w,'answer index out of range')
            if fen:
                b=valid(w,fen)
                if b and s.get('computed')=='state':
                    a=0 if b.is_checkmate() else 1 if b.is_stalemate() else 2 if b.is_check() else 3
                    if a!=s['answer']: err(w,'state quiz answer wrong')
        elif t=='playout':
            b=valid(w,fen)
            if b and eng:
                sc=ev(b,18); v=sc.score(mate_score=100000)
                if s.get('rung') is not None:
                    # mini-game vs a kid-level bot: the start must at least be fair for the child
                    if v < -100: err(w,f"mini-game start is losing for the child: {sc}")
                elif s.get('goal','mate')=='mate':
                    if v<1000 and not (len(b.piece_map())<=3 and v>300): err(w,f"playout not winning: {sc}")  # K+R or K+Q vs lone K is a book win (SF often scores KRK only ~+400)
                elif v<500: err(w,f"{s.get('goal')} playout vs full-strength engine not winning: {sc}")
        elif t=='game': pass
        else: err(w,f"unknown type {t}")

# ---- puzzles ----
P=json.load(open(os.path.join(A,'content/puzzles.json')))
for p in P['puzzles']:
    checked['puzzles']+=1; w='puzzle '+p['id']
    b=valid(w,p['fen'])
    if not b: continue
    for i,m in enumerate(p['moves'].split()):
        mv=chess.Move.from_uci(m)
        if mv not in b.legal_moves: err(w,f"move {i} {m} illegal"); break
        b.push(mv)
    else:
        if 'mateIn1' in p['themes'] or 'mateIn2' in p['themes']:
            if not b.is_checkmate(): err(w,'mate puzzle does not end in mate')

# ---- challenges ----
C=json.load(open(os.path.join(A,'content/challenges.json')))
for c in C['challenges']:
    checked['challenges']+=1; w='challenge '+c['id']
    if c['unlock'] not in ids: err(w,'unknown unlock lesson')
    b=valid(w,c['fen'])
    if not b or not eng: continue
    kid=chess.WHITE if c.get('kidColor',0)==0 else chess.BLACK
    if b.turn!=kid: err(w,"kid is not to move")
    sc=ev(b,20)
    v=sc.score(mate_score=100000)
    lone=len(b.piece_map())<=3 and any(b.piece_type_at(q) in (chess.ROOK,chess.QUEEN) and b.color_at(q)==kid for q in b.piece_map())
    if c['goal'] in('mate','win','promote') and v<500 and not (lone and v>300): err(w,f"{c['goal']} goal but eval {sc}")  # K+R/K+Q vs K is a book win
    if c['goal']=='draw' and abs(v)>80: err(w,f"draw goal but eval {sc}")
    if c['goal']=='survive' and v<-100: err(w,f"survive goal but eval {sc}")
    c['_eval']=str(sc)

# ---- Polgár/Steps mate pages ----
MP=json.load(open(os.path.join(A,'content/mates.json')))
seenp=set()
for pg_ in MP['pages']:
    checked['mate_pages']=checked.get('mate_pages',0)+1; w='page '+pg_['id']
    if len(pg_['puzzles'])!=MP['pageSize']: err(w,'page is not 12 puzzles')
    n=int(pg_['kind'][1])
    for q in pg_['puzzles']:
        checked['mate_puzzles']=checked.get('mate_puzzles',0)+1
        if q['id'] in seenp: err(w,f"duplicate puzzle {q['id']}")
        seenp.add(q['id'])
        b=valid(w,q['fen'])
        if not b: continue
        mv=q['moves'].split()
        if len(mv)!=2*n: err(w,f"{q['id']}: {len(mv)} plies for mate in {n}")
        ok=True
        for u in mv:
            m=chess.Move.from_uci(u)
            if m not in b.legal_moves: err(w,f"{q['id']}: illegal {u}"); ok=False; break
            b.push(m)
        if ok and not b.is_checkmate(): err(w,f"{q['id']}: does not end in mate")
core=[p_ for p_ in MP['pages'] if p_['core']]
for k in ('m1','m2','m3'):
    if not any(p_['kind']==k for p_ in core): err('pages',f'no core pages for {k}')

# ---- GM library (read from ../content so a file swap is validated too) ----
CDIR=os.path.join(ROOT,'..','content')
lib=json.load(open(os.path.join(CDIR,'gm_library.json')))
pg=io.StringIO(open(os.path.join(CDIR,'gm_library.pgn')).read()); games={}
while (g:=chess.pgn.read_game(pg)):
    if g.errors: err('pgn '+g.headers.get('GameId','?'),f"parse errors {g.errors}")
    games[g.headers.get('GameId')]=g
def nosuffix(x): return x.rstrip('+#!?')
for gm in lib['games']:
    checked['gm_games']+=1; w='gm '+gm['id']
    g=games.get(gm['id'])
    if not g: err(w,'no PGN with this GameId'); continue
    if not gm.get('moments'): err(w,'no moments'); continue
    if not gm.get('comment'): warn(w,'no intro comment')
    moves=list(g.mainline_moves()); b=g.board()
    stops={m_['ply']-1:m_ for m_ in gm['moments']}
    for ply,m in enumerate(moves):
        if ply in stops:
            checked['gm_stops']+=1; s_=stops[ply]
            san=b.san(m)
            if nosuffix(san)!=nosuffix(s_['san']): err(w,f"moment ply {ply+1}: PGN move {san} != {s_['san']}")
            if nosuffix(s_['san']) not in [nosuffix(a) for a in s_['accept']]: err(w,f"moment ply {ply+1}: master move not in accept")
            if not s_.get('idea'): err(w,f"moment ply {ply+1}: no idea text")
            if s_.get('hint2_square') and b.piece_at(chess.parse_square(s_['hint2_square'])) is None: err(w,f"moment ply {ply+1}: hint square empty")
            accm=[]
            for a in s_['accept']:
                try: accm.append(b.parse_san(a))
                except Exception: err(w,f"moment ply {ply+1}: {a} illegal")
            if eng and FULLGM:
                ms=ev(b,14,m).score(mate_score=100000)
                for am in accm:
                    if am==m: continue
                    sa=ev(b,14,am).score(mate_score=100000)
                    if sa < ms-60:
                        warn(w,f"moment ply {ply+1}: accepted {b.san(am)} much worse than master move ({sa} vs {ms}); the app will not accept it")
                        GM_REJECT.setdefault(gm['id'],{}).setdefault(str(ply+1),[]).append(b.san(am))
        b.push(m)
    if max(stops)>=len(moves): err(w,'moment past end of game')

if eng and FULLGM:
    json.dump(dict(note="Accepted moves the engine found clearly worse than the master move (depth 14, >60 cp). Written by validate_content.py; the app drops them.",reject=GM_REJECT),open(os.path.join(A,'content/gm_accept_overrides.json'),'w'),indent=1)
if eng: eng.quit()
print(json.dumps(checked)); print(f"{len(warns)} warnings")
for x in warns[:20]: print('  warn',x)
for c in C['challenges']: print('  challenge',c['id'],c.get('_eval'))
if errors:
    print(f"{len(errors)} ERRORS"); [print('  ',e) for e in errors]; sys.exit(1)
print('ALL CONTENT VALID')
