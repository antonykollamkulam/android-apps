"""Authoring script for Learn content -> app/src/main/assets/content/lessons.json.
Answers (accepted moves, tap squares, quiz answers, star pars) are COMPUTED with python-chess so they
cannot drift from the position. tools/validate_content.py re-checks everything (plus Stockfish)."""
import chess, json, os, random, itertools
ROOT=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
GM=json.load(open(os.path.join(ROOT,'tools/legacy_gm/library.json')))
rnd=random.Random(7)
N=chess.square_name; S=chess.parse_square

def B(fen): return chess.Board(fen)
def talk(say,fen=None,arrows=(),marks=()):
    d=dict(type='talk',say=say)
    if fen: d['fen']=fen
    if arrows: d['arrows']=[list(a) for a in arrows]
    if marks: d['marks']=list(marks)
    return d
def demo(say,fen,moves):
    b=B(fen); [b.push_uci(m) for m in moves]
    return dict(type='demo',say=say,fen=fen,moves=list(moves))

# ---------- free-movement star mazes (no kings needed) ----------
def free_moves(fen,sq):
    b=chess.Board(fen); p=b.piece_at(sq); out=[]
    if p.piece_type==chess.PAWN:
        d=8 if p.color else -8; t=sq+d
        if 0<=t<64 and not b.piece_at(t):
            out.append(t)
            if chess.square_rank(sq)==(1 if p.color else 6) and not b.piece_at(t+d): out.append(t+d)
        return out
    for t in chess.SquareSet(b.attacks(sq)):
        q=b.piece_at(t)
        if not q or q.color!=p.color: out.append(t)
    return out
def place(fen,frm,to):
    b=chess.Board(fen); p=b.remove_piece_at(frm); b.set_piece_at(to,p); return b.fen()
def star_par(fen,hero,stars):
    # BFS over (square, collected-set)
    from collections import deque
    start=(hero,frozenset()); seen={start:0}; q=deque([(fen,hero,frozenset())])
    while q:
        f,h,got=q.popleft(); dist=seen[(h,got)]
        if len(got)==len(stars): return dist
        for t in free_moves(f,h):
            g2=got|({t} if t in stars else set())
            k=(t,frozenset(g2))
            if k not in seen: seen[k]=dist+1; q.append((place(f,h,t),t,frozenset(g2)))
    return None
def stars(say,fen,hero,starsq,hint=None):
    st=[S(s) for s in starsq]; par=star_par(fen,S(hero),set(st))
    assert par is not None,(fen,hero,starsq)
    d=dict(type='stars',say=say,fen=fen,hero=hero,stars=list(starsq),par=par)
    if hint: d['hint']=hint
    return d
def gen_stars(piece,n,count,blockers=0,say=None,seed=0):
    r=random.Random(seed); out=[]
    while len(out)<count:
        hero=r.randrange(64); b=chess.Board(None); b.set_piece_at(hero,chess.Piece.from_symbol(piece))
        for _ in range(blockers):
            s=r.randrange(64)
            if s!=hero and not b.piece_at(s): b.set_piece_at(s,chess.Piece.from_symbol('P'))
        empties=[s for s in range(64) if not b.piece_at(s)]
        if piece=='B': empties=[s for s in empties if (chess.square_file(s)+chess.square_rank(s))%2==(chess.square_file(hero)+chess.square_rank(hero))%2]
        st=r.sample(empties,n)
        fen=b.fen()
        par=star_par(fen,hero,set(st))
        if par is None or par>n+2 or par<n: continue
        out.append(stars(say or "Collect all the stars!",fen,N(hero),[N(s) for s in st]))
    return out

# ---------- move tasks ----------
def legal_targets(fen,goal,**kw):
    b=B(fen); assert b.is_valid(),fen; ms=list(b.legal_moves)
    if goal=='mate': acc=[m for m in ms if (b.push(m) or b.is_checkmate()) | (b.pop() and False)]
    elif goal=='to': acc=[m for m in ms if m.to_square==S(kw['to']) and (kw.get('frm') is None or m.from_square==S(kw['frm']))]
    elif goal=='capture': acc=[m for m in ms if m.to_square==S(kw['target']) and b.is_capture(m)]
    elif goal=='castle': acc=[m for m in ms if b.is_castling(m) and (kw.get('side') is None or (kw['side']=='K')==b.is_kingside_castling(m))]
    elif goal=='ep': acc=[m for m in ms if b.is_en_passant(m)]
    elif goal=='promote': acc=[m for m in ms if m.promotion==chess.QUEEN]
    elif goal=='escape': acc=ms
    elif goal=='uci': acc=[chess.Move.from_uci(u) for u in kw['moves']]
    elif goal=='check': acc=[m for m in ms if b.gives_check(m) and (kw.get('piece') is None or b.piece_type_at(m.from_square)==kw['piece'])]
    elif goal=='safe':  # move the attacked piece on frm to a square where it is not attacked
        acc=[]
        for m in ms:
            if m.from_square!=S(kw['frm']): continue
            b.push(m); ok=not b.is_attacked_by(b.turn,m.to_square); b.pop()
            if ok: acc.append(m)
    else: raise ValueError(goal)
    for m in acc: assert m in ms,(fen,m)
    assert acc,(fen,goal,kw)
    return [m.uci() for m in acc]
def move(say,fen,goal,hint=None,praise=None,**kw):
    d=dict(type='move',say=say,fen=fen,goal=goal,accept=legal_targets(fen,goal,**kw))
    if hint: d['hint']=hint
    if praise: d['praise']=praise
    if kw.get('frm'): d['heroSquare']=kw['frm']
    return d
def line(say,fen,moves,hint=None):
    b=B(fen); [b.push_uci(m) for m in moves]
    d=dict(type='line',say=say,fen=fen,moves=list(moves))
    if hint: d['hint']=hint
    return d
def tap(say,fen,frm,free=False):
    if free: ans=[N(t) for t in free_moves(fen,S(frm))]
    else:
        b=B(fen); ans=sorted({N(m.to_square) for m in b.legal_moves if m.from_square==S(frm)})
    return dict(type='tap',say=say,fen=fen,hero=frm,answer=sorted(ans))
def quiz(say,options,answer,fen=None):
    d=dict(type='quiz',say=say,options=options,answer=answer)
    if fen: d['fen']=fen
    return d
def quiz_state(say,fen):
    b=B(fen); ans=0 if b.is_checkmate() else 1 if b.is_stalemate() else 2 if b.is_check() else 3
    return dict(type='quiz',say=say,fen=fen,options=['Checkmate','Stalemate','Just check','Nothing yet'],icons=['👑','🤝','⚡','🙂'],answer=ans,computed='state')
def playout(say,fen,goal='mate',maxMoves=20,hint=None,rung=None):
    """Play-out from a position. goal: mate | promote (first to make a queen wins) | clear (capture every enemy pawn/piece).
    rung=None: full-strength Stockfish ("win this as White"); rung=n: a kid-level ladder bot (mini-games)."""
    assert B(fen).is_valid(), fen
    assert goal in ('mate','promote','clear'), goal
    d=dict(type='playout',say=say,fen=fen,goal=goal,maxMoves=maxMoves)
    if hint: d['hint']=hint
    if rung is not None: d['rung']=rung; d['opponent']='ladder'
    return d
def minigame(say,fen,goal,maxMoves=20,hint=None,rung=0):
    return playout(say,fen,goal,maxMoves,hint,rung)
def game(say,rung=0,kidColor=0):
    return dict(type='game',say=say,rung=rung,kidColor=kidColor)
def gm(gid,idx,lead=None):
    g=next(x for x in GM['games'] if x['id']==gid); st=g['stops'][idx]
    # replay to stop
    import chess.pgn, io
    pg=open(os.path.join(ROOT,'tools/legacy_gm/library.pgn')).read()
    games=[]; f=io.StringIO(pg)
    while (x:=chess.pgn.read_game(f)): games.append(x)
    pgn=next(x for x in games if x.headers['GameId']==gid)
    b=pgn.board()
    for i,m in enumerate(pgn.mainline_moves()):
        if i==st['ply']: break
        b.push(m)
    return dict(type='move',say=(lead or f"{g['legend']} found a super move here. Can you find it?"),fen=b.fen(),goal='gm',accept=st['accept'],
                praise=st['say'],gm=dict(id=gid,legend=g['legend'],year=g['year']))

E='8/8/8/8/8/8/8/8 w - - 0 1'
def put(pieces,turn='w'):
    b=chess.Board(None)
    for sym,sq in pieces: b.set_piece_at(S(sq),chess.Piece.from_symbol(sym))
    b.turn = chess.WHITE if turn=='w' else chess.BLACK
    return b.fen()

lessons=[]; units=[]
def L(uid,lid,title,emoji,steps,kind='lesson',passMark=None,teaches=()):
    d=dict(id=lid,unit=uid,title=title,emoji=emoji,kind=kind,steps=steps,teaches=list(teaches))
    if passMark: d['pass']=passMark
    lessons.append(d); return lid
def U(uid,phase,title,emoji,lids,color):
    units.append(dict(id=uid,phase=phase,title=title,emoji=emoji,lessons=lids,color=color))

# ======================= PHASE 1: Recap & Superpowers =======================
u='p1u1'; ids=[]
ids.append(L(u,'p1-board','The Chess Board','🏁',[
  talk("Hi! I'm Piper. This is the chess board. It has 64 squares, light and dark.",E),
  talk("Look at the corner by your right hand. It is always a light square. Light on the right!",E,marks=['h1']),
  talk("Lines going up are called files. Lines going across are called ranks.",E,arrows=[('e1','e8'),('a4','h4')]),
  demo("Here comes the army! Every piece has its own home square.",chess.STARTING_FEN,[]),
  quiz("Which corner square is by your right hand?",['Light','Dark'],0),
  quiz("How many squares are on the board?",['32','64','100'],1),
  quiz("Who moves first in chess?",['White','Black'],0),
]))
ids.append(L(u,'p1-rook1','Rook Roads','🏰',[
  talk("This is the rook. It looks like a castle tower.",put([('R','d4')])),
  talk("The rook zooms in straight lines: up, down, left and right. As far as it likes!",put([('R','d4')]),arrows=[('d4','d8'),('d4','d1'),('d4','a4'),('d4','h4')]),
  demo("Watch the rook zoom across the board.",put([('R','a1'),('k','h8'),('K','e3')]),['a1','a7'][:0] or []),
  *gen_stars('R',1,3,say="Move the rook onto the star!",seed=11),
  *gen_stars('R',2,2,say="Collect both stars with your rook!",seed=12),
  tap("Tap every square the rook can go to.",put([('R','d4')]),'d4',free=True),
  quiz("How does the rook move?",['Straight lines','Diagonals','Jumping'],0),
],teaches=['rook']))
ids.append(L(u,'p1-rook2','Rook Captures','🍎',[
  talk("The rook can't jump over pieces. Its own pieces block the road.",put([('R','a1'),('P','a4'),('P','d1')]),marks=['a4','d1']),
  talk("To capture, the rook lands on an enemy piece and takes its place.",put([('R','a1'),('p','a6')]),arrows=[('a1','a6')]),
  *gen_stars('R',3,3,blockers=3,say="Collect all the stars. Watch out for the pawns in the way!",seed=21),
  move("Capture the black knight with your rook!",put([('K','g1'),('R','b2'),('n','b7'),('k','g8'),('p','f7'),('p','g7'),('p','h7')]),'capture',target='b7',hint="Look straight up from your rook."),
  move("Which rook move takes the bishop?",put([('K','g1'),('R','a3'),('b','f3'),('k','g8')]),'capture',target='f3',hint="Zoom along the row."),
  quiz("Can a rook jump over a piece?",['Yes','No'],1),
  minigame("Rook War! Gobble all three black pawns before one becomes a queen.",'6k1/8/1p1p1p2/8/8/8/8/R5K1 w - - 0 1','clear',maxMoves=14),
],teaches=['rook']))
ids.append(L(u,'p1-bishop1','Bishop Slides','⛪',[
  talk("This is the bishop. It wears a pointy hat.",put([('B','d4')])),
  talk("The bishop slides on diagonals, corner to corner.",put([('B','d4')]),arrows=[('d4','h8'),('d4','a7'),('d4','a1'),('d4','g1')]),
  talk("A bishop on a light square stays on light squares forever!",put([('B','c4'),('B','f4')]),marks=['c4','f4']),
  *gen_stars('B',1,3,say="Slide the bishop onto the star!",seed=31),
  *gen_stars('B',2,2,say="Collect both stars with your bishop!",seed=32),
  tap("Tap every square the bishop can reach.",put([('B','e5')]),'e5',free=True),
  quiz("How does the bishop move?",['Straight lines','Diagonals','Jumping'],1),
],teaches=['bishop']))
ids.append(L(u,'p1-bishop2','Bishop Captures','🎯',[
  talk("Like the rook, the bishop stops when something is in the way.",put([('B','c1'),('P','e3')]),marks=['e3']),
  *gen_stars('B',3,3,blockers=3,say="Collect the stars. Go around the pawns!",seed=41),
  move("Capture the black rook with your bishop!",put([('K','g1'),('B','b2'),('r','g7'),('k','a8')]),'capture',target='g7',hint="Follow the long diagonal."),
  move("Take the free knight!",put([('K','e1'),('B','f1'),('n','b5'),('k','e8')]),'capture',target='b5'),
  quiz("A bishop on a dark square can reach...",['Only dark squares','Only light squares','Any square'],0),
  minigame("Bishop War! Slide and gobble both pawns before one becomes a queen.",'k7/2p5/4p3/8/8/8/8/2B3K1 w - - 0 1','clear',maxMoves=14),
],teaches=['bishop']))
ids.append(L(u,'p1-queen','The Mighty Queen','👑',[
  talk("The queen is the strongest piece. She moves like a rook and a bishop together!",put([('Q','d4')]),arrows=[('d4','d8'),('d4','h8'),('d4','h4'),('d4','g1')]),
  *gen_stars('Q',2,3,say="Collect the stars with your queen!",seed=51),
  *gen_stars('Q',3,2,blockers=4,say="Collect the stars. Pawns are in the way!",seed=52),
  tap("Tap every square the queen can go to.",put([('Q','c3'),('P','e5'),('P','c6')]),'c3',free=True),
  move("Capture the rook with your queen!",put([('K','g1'),('Q','d1'),('r','d7'),('k','g8'),('p','g7'),('p','h7'),('p','f7')]),'capture',target='d7'),
  move("Take the bishop on a diagonal!",put([('K','g1'),('Q','c2'),('b','g6'),('k','a8')]),'capture',target='g6'),
  quiz("The queen moves like...",['A rook and a bishop','A knight','A pawn'],0),
  minigame("Queen War! Gobble all four pawns with your queen.",'7k/8/8/p1p1p1p1/8/8/8/3Q2K1 w - - 0 1','clear',maxMoves=12),
],teaches=['queen']))
ids.append(L(u,'p1-knight1','Knight Hops','🐴',[
  talk("This is the knight, the horse. It moves in an L shape: two squares, then one to the side.",put([('N','d4')]),marks=['c6','e6','f5','f3','e2','c2','b3','b5']),
  talk("The knight is the only piece that can jump over other pieces!",put([('N','b1'),('P','a2'),('P','b2'),('P','c2')]),arrows=[('b1','c3')]),
  *gen_stars('N',1,3,say="Hop the knight onto the star!",seed=61),
  tap("Tap all the squares this knight can jump to.",put([('N','e4')]),'e4',free=True),
  tap("Knights in the corner have fewer jumps. Tap them all!",put([('N','a1')]),'a1',free=True),
  quiz("Can a knight jump over pieces?",['Yes','No'],0),
],teaches=['knight']))
ids.append(L(u,'p1-knight2',"Knight's Maze",'🌀',[
  talk("Knights need a few hops to go far. Let's practise!",put([('N','b1')])),
  *gen_stars('N',2,3,say="Collect both stars with the knight!",seed=71),
  *gen_stars('N',2,2,blockers=4,say="Collect the stars! Hop over the pawns.",seed=72),
  move("Capture the queen with your knight!",put([('K','g1'),('N','e5'),('q','d7'),('k','a8')]),'capture',target='d7',hint="Two up, one to the side."),
  move("Find the knight jump that takes the rook!",put([('K','g1'),('N','c3'),('r','b5'),('k','h8')]),'capture',target='b5'),
  quiz("How does the knight move?",['In an L shape','Straight lines','One square'],0),
  minigame("Knight War! Hop and gobble both pawns before one becomes a queen.",'7k/1p4p1/8/8/8/8/8/4N1K1 w - - 0 1','clear',maxMoves=16,hint="Get in front of a pawn, then catch it."),
],teaches=['knight']))
ids.append(L(u,'p1-king','The King','🤴',[
  talk("This is the king, the most important piece. He moves one square in any direction.",put([('K','e4')]),marks=['d3','d4','d5','e3','e5','f3','f4','f5']),
  talk("The king must never step where an enemy can capture him.",put([('K','e1'),('r','a2'),('k','e8')]),marks=['d2','e2','f2']),
  *gen_stars('K',1,3,say="Walk the king to the star!",seed=81),
  *gen_stars('K',2,2,say="Walk the king to both stars!",seed=82),
  move("Your king is in danger! Move him to a safe square.",put([('K','e4'),('r','e8'),('k','a8')]),'escape',hint="Step off the rook's road."),
  quiz("How far can the king move?",['One square','Two squares','As far as he likes'],0),
  minigame("King Catch! Walk your king and gobble the black pawn before it becomes a queen.",'7k/8/8/8/2p5/8/8/4K3 w - - 0 1','clear',maxMoves=8,hint="Walk toward the pawn's path."),
],teaches=['king']))
ids.append(L(u,'p1-pawn1','Pawn Steps','♟️',[
  talk("This is the pawn. Pawns march forward, one square at a time.",put([('P','e3')]),arrows=[('e3','e4')]),
  talk("On its very first move, a pawn may take two steps!",put([('P','e2')]),arrows=[('e2','e4')]),
  talk("Pawns capture differently: one square diagonally forward.",put([('P','e4'),('p','d5'),('p','e5')]),arrows=[('e4','d5')]),
  move("Push the pawn two squares!",put([('K','g1'),('P','d2'),('k','g8')]),'to',frm='d2',to='d4'),
  move("Capture with your pawn!",put([('K','g1'),('P','c4'),('n','b5'),('p','c5'),('k','g8')]),'capture',target='b5',hint="Pawns capture diagonally."),
  move("Which pawn can capture the bishop?",put([('K','g1'),('P','a3'),('P','e3'),('P','f4'),('b','g5'),('k','g8')]),'capture',target='g5'),
  quiz("Which way do pawns capture?",['Straight ahead','Diagonally forward','Backwards'],1),
],teaches=['pawn']))
ids.append(L(u,'p1-pawn2','Pawn Wars','⚔️',[
  talk("In Pawn Wars, only pawns play. Get a pawn to the last row to win!",'4k3/pppppppp/8/8/8/8/PPPPPPPP/4K3 w - - 0 1'),
  move("Black's pawn is blocking yours. Pawns can't capture straight ahead! Push a different pawn.",put([('K','a1'),('P','d4'),('p','d5'),('P','g2'),('k','a8')]),'to',frm='g2',to='g4'),
  move("Capture the pawn and open the road!",put([('K','a1'),('P','e4'),('p','d5'),('p','f5'),('k','h8')]),'capture',target='d5'),
  move("Race! Push your pawn closer to the end.",put([('K','a1'),('P','h5'),('k','c8')]),'to',frm='h5',to='h6'),
  quiz("Can a pawn move backwards?",['Yes','No'],1),
  minigame("Pawn Wars! Only pawns fight. Make a queen first to win!",'7k/pppp4/8/8/8/8/PPPP4/7K w - - 0 1','promote',maxMoves=20,hint="Capture black pawns that come close, and race a free pawn!"),
],teaches=['pawn']))
ids.append(L(u,'p1u1-check','Piece Party: Test','🎉',[
  stars("Rook test: collect the stars!",put([('R','a1'),('P','c3')]),'a1',['a8','h8']),
  stars("Bishop test: collect the stars!",put([('B','c1'),('P','e3')]),'c1',['a3','h6']),
  stars("Knight test: hop to the star!",put([('N','g1')]),'g1',['e4']),
  stars("Queen test: collect the stars!",put([('Q','d1'),('P','d4')]),'d1',['h5','a4']),
  move("Capture the rook!",put([('K','g1'),('B','e2'),('r','a6'),('k','h8')]),'capture',target='a6'),
  move("Capture with the knight!",put([('K','g1'),('N','f3'),('q','e5'),('k','h8')]),'capture',target='e5'),
  move("Capture with a pawn!",put([('K','g1'),('P','d4'),('r','e5'),('k','h8')]),'capture',target='e5'),
  quiz("Which piece can jump?",['Knight','Bishop','Rook'],0),
  quiz("Which piece is strongest?",['Pawn','Queen','Knight'],1),
  quiz("The king moves...",['One square','Like a rook'],0),
],kind='mastery',passMark=0.8))
order=['p1-board','p1-pawn1','p1-pawn2','p1-king','p1-rook1','p1-rook2','p1-knight1','p1-knight2','p1-bishop1','p1-bishop2','p1-queen','p1u1-check']
assert sorted(order)==sorted(ids), ids
U(u,1,'Meet the Pieces','♞',order,'#6366F1')

u='p1u2'; ids=[]
ids.append(L(u,'p1-promo','Pawn Becomes a Queen','✨',[
  talk("When a pawn reaches the very last row, it turns into a new piece. Most of the time, pick a queen!",put([('P','e7'),('K','a1'),('k','h3')])),
  demo("Watch! The pawn steps to the end and becomes a queen.",put([('P','e7'),('K','a1'),('k','h3')]),['e7e8q']),
  move("Push your pawn to the end and make a queen!",put([('P','b7'),('K','g1'),('k','g7')]),'promote'),
  move("Capture and promote at the same time!",put([('P','g7'),('r','h8'),('n','g8'),('K','a1'),('k','c6')]),'promote',hint="Pawns capture diagonally, even when they promote."),
  move("Promote with check!",put([('P','d7'),('K','a1'),('k','h8')]),'promote'),
  quiz("Where must a pawn go to promote?",['The middle','The last row','Any corner'],1),
],teaches=['promotion']))
ids.append(L(u,'p1-castle1','Castling: The King Hides','🏯',[
  talk("Castling is a special move. The king steps two squares toward a rook, and the rook jumps over him.",'r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1',arrows=[('e1','g1')]),
  demo("Short castling: king to g1, rook to f1. Now the king is safe in his castle.",'r3k2r/pppppppp/8/8/8/8/PPPPPPPP/R3K2R w KQkq - 0 1',['e1g1']),
  demo("Long castling: king to c1, rook to d1.",'r3k2r/pppppppp/8/8/8/8/PPPPPPPP/R3K2R w KQkq - 0 1',['e1c1']),
  move("Castle short! Move your king two squares toward the h-rook.",'r3k2r/pppppppp/8/8/8/8/PPPPPPPP/R3K2R w KQkq - 0 1','castle',side='K',hint="Drag the king to g1."),
  move("Now castle long!",'r3k2r/pppppppp/8/8/8/8/PPPPPPPP/R3K2R w KQkq - 0 1','castle',side='Q',hint="Drag the king to c1."),
  move("Your knight and bishop are out of the way. Now castle!",'rnbqk2r/pppp1ppp/5n2/2b1p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4','castle'),
],teaches=['castling']))
ids.append(L(u,'p1-castle2','When You Can\'t Castle','🚫',[
  talk("You can't castle if the king or that rook has moved before.",'4k3/8/8/8/8/8/8/R3K2R w - - 0 1'),
  talk("You can't castle out of check, through check, or into check.",'4kr2/8/8/8/8/8/8/R3K2R w KQ - 0 1',marks=['f1']),
  quiz("The bishop watches f1. Can White castle short here?",['Yes','No'],1,fen='4k3/8/8/2b5/8/8/8/R3K2R w KQ - 0 1'),
  quiz("Nothing attacks the king's path. Can White castle short?",['Yes','No'],0,fen='4k3/8/8/8/8/8/8/R3K2R w KQ - 0 1'),
  move("Short castling is blocked, but long castling is fine. Castle long!",'4k3/8/8/2b5/8/8/8/R3K2R w KQ - 0 1','castle',side='Q'),
  quiz("The king is in check. Can he castle to escape?",['Yes','No'],1,fen='4r1k1/8/8/8/8/8/8/R3K2R w KQ - 0 1'),
],teaches=['castling']))
ids.append(L(u,'p1-ep','En Passant','👻',[
  talk("Here is a sneaky pawn trick called en passant. It means 'in passing'.",'4k3/8/8/4P3/8/8/8/4K3 w - - 0 1'),
  demo("Black's pawn jumps two squares and lands right next to yours.",'4k3/3p4/8/4P3/8/8/8/4K3 b - - 0 1',['d7d5']),
  demo("Your pawn can capture it as if it had moved only one square! You must do it right away.",'4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 2',['e5d6']),
  move("Black's pawn just jumped past. Capture en passant!",'4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 2','ep',hint="Move your pawn diagonally behind the black pawn."),
  move("Again! Capture en passant.",'6k1/8/8/5Pp1/8/8/8/1K6 w - g6 0 2','ep'),
  move("This time you are Black. Capture en passant!",'4k3/8/8/8/2Pp4/8/8/4K3 b - c3 0 1','ep'),
  quiz("When can you capture en passant?",['Right after the pawn jumps','Any time later'],0),
],teaches=['en passant']))
ids.append(L(u,'p1-values','Piece Points','🍬',[
  talk("Pieces are worth different candy coins. Pawn 1, knight 3, bishop 3, rook 5, queen 9.",chess.STARTING_FEN),
  talk("The king is priceless. If he is trapped, the game is over!",chess.STARTING_FEN,marks=['e1','e8']),
  quiz("Which is worth more?",['Rook','Knight'],0),
  quiz("Which is worth more?",['Queen','Two rooks','They are the same'],1),
  quiz("You give a knight and get a rook. Good trade?",['Good trade','Bad trade'],0),
  quiz("You give a queen and get a pawn. Good trade?",['Good trade','Bad trade'],1),
  move("Take the most valuable piece you can!",put([('K','g1'),('N','d4'),('q','e6'),('r','b5'),('p','f5'),('k','h8')]),'capture',target='e6'),
],teaches=['values']))
ids.append(L(u,'p1u2-check','Superpowers: Test','🎉',[
  move("Make a queen!",put([('P','c7'),('K','g1'),('k','g7')]),'promote'),
  move("Castle short!",'r3k2r/pppppppp/8/8/8/8/PPPPPPPP/R3K2R w KQkq - 0 1','castle',side='K'),
  move("Capture en passant!",'4k3/8/8/1pP5/8/8/8/4K3 w - b6 0 2','ep'),
  quiz("Can you castle through check?",['Yes','No'],1),
  quiz("Which is worth more?",['Bishop','Rook'],1),
  move("Take the biggest piece!",put([('K','g1'),('B','c4'),('r','f7'),('n','a6'),('k','h8')]),'capture',target='f7'),
],kind='mastery',passMark=0.8))
U(u,1,'Superpowers','✨',ids,'#F59E0B')

u='p1u3'; ids=[]
ids.append(L(u,'p1-check1','Check!','⚡',[
  talk("When a piece attacks the king, it is called check. The king must escape right away!",'4k3/8/8/8/8/8/8/R3K3 b - - 0 1'.replace('R3K3','4KR2') if False else put([('k','e8'),('R','e1'),('K','a1')],'b'),arrows=[('e1','e8')]),
  talk("There are three ways out: move the king, block the check, or capture the attacker.",put([('k','e8'),('R','e1'),('K','a1')],'b')),
  move("Give check with your rook!",put([('K','a1'),('R','h2'),('k','e8')]),'check',hint="Put the rook on the king's row or file."),
  move("Give check with your bishop!",put([('K','a1'),('B','d3'),('k','e8')]),'check'),
  move("Give check with your knight!",put([('K','a1'),('N','e4'),('k','e8')]),'check'),
  quiz_state("Is the black king in check?",put([('k','e8'),('Q','e2'),('K','a1')],'b')),
],teaches=['check']))
ids.append(L(u,'p1-check2','Escape the Check','🏃',[
  move("Your king is in check! Move him to safety.",put([('K','e1'),('r','e8'),('k','a8'),('P','d2'),('P','f2')]),'escape',hint="Find a square the rook can't reach."),
  move("Block the check with your bishop!",put([('K','e1'),('B','g5'),('r','e8'),('k','a8'),('P','d2'),('P','f2')]),'uci',moves=['g5e3'],hint="Put the bishop between the king and the rook, on a square where the rook can't take it."),
  move("Capture the piece that gives check!",put([('K','g1'),('Q','d1'),('r','d8'),('n','e2'),('k','a8'),('P','f2'),('P','g2'),('P','h2')]),'capture',target='e2'),
  move("Check from a knight can't be blocked. Escape!",put([('K','e1'),('n','d3'),('k','a8'),('P','e2'),('P','d2')]),'escape'),
  quiz("Which check can you NOT block?",['Knight check','Rook check'],0),
],teaches=['check']))
ids.append(L(u,'p1-mate1','Checkmate!','👑',[
  talk("Checkmate means the king is in check and can't escape. Checkmate wins the game!",'6k1/5ppp/8/8/8/8/8/1R4K1 w - - 0 1'),
  demo("The rook gives check on the back row. The king's own pawns trap him. Checkmate!",'6k1/5ppp/8/8/8/8/8/1R4K1 w - - 0 1',['b1b8']),
  move("Checkmate in one move!",'6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1','mate',hint="Use the back row."),
  move("Checkmate with the queen!",'7k/6pp/8/8/8/8/8/Q5K1 w - - 0 1'.replace('7k/6pp','6k1/5ppp'),'mate'),
  move("Queen checkmate! The king helps.",'k7/8/1K6/8/8/8/7Q/8 w - - 0 1','mate'),
  move("Find the checkmate!",'6k1/r4ppp/8/8/8/8/5PPP/3R2K1 w - - 0 1','mate'),
  quiz_state("Checkmate or just check?",'6k1/5ppp/8/8/8/8/8/1R4K1 b - - 0 1'.replace('1R4K1 b','6K1 b').replace('6k1/5ppp','1R4k1/5ppp')),
],teaches=['checkmate']))
ids.append(L(u,'p1-mate2','Checkmate or Stalemate?','🤝',[
  talk("Stalemate is when it's your turn, you are NOT in check, but you have no legal move. It's a draw!",'7k/5Q2/6K1/8/8/8/8/8 b - - 0 1'),
  talk("Stalemate is a draw, so be careful! Always leave the king a square to move.",'7k/5Q2/6K1/8/8/8/8/8 b - - 0 1',marks=['h8']),
  quiz_state("What is this?",'7k/5Q2/6K1/8/8/8/8/8 b - - 0 1'),
  quiz_state("What is this?",'7k/6Q1/6K1/8/8/8/8/8 b - - 0 1'),
  quiz_state("What is this?",'k7/2Q5/1K6/8/8/8/8/8 b - - 0 1'),
  quiz_state("What is this?",'k7/8/1K6/8/8/8/8/2Q5 b - - 0 1'),
  move("Checkmate, not stalemate!",'7k/8/6K1/8/8/8/8/5Q2 w - - 0 1','mate'),
],teaches=['checkmate','stalemate']))
ids.append(L(u,'p1-safe','Is My Piece Safe?','🛡️',[
  talk("Before every move, ask: can my piece be taken? A piece with no guard is hanging.",put([('K','g1'),('N','e5'),('p','d6'),('k','g8')]),marks=['e5']),
  move("Black left a piece hanging. Take it for free!",put([('K','g1'),('R','d1'),('b','d6'),('k','g8'),('p','g7'),('p','h7'),('p','f7')]),'capture',target='d6'),
  move("Take the free knight!",put([('K','g1'),('Q','d1'),('n','h5'),('k','g8'),('p','g7'),('p','f7')]),'capture',target='h5'),
  move("Your knight is attacked by a pawn! Move it to a safe square.",put([('K','g1'),('N','e5'),('p','d6'),('k','g8')]),'safe',frm='e5'),
  move("Your bishop is attacked! Save it.",put([('K','g1'),('B','c4'),('p','b5'),('k','h8')]),'safe',frm='c4'),
  quiz("A hanging piece is a piece that...",['Has no guard','Is in the corner'],0),
],teaches=['hanging pieces']))
ids.append(L(u,'p1-kqk','Queen Checkmate','🔲',[
  talk("With a queen and king you can always checkmate. The queen builds a box around the king.",'8/8/8/4k3/8/8/8/3QK3 w - - 0 1'),
  talk("Make the box smaller and smaller. Then bring your king close to help.",'8/8/8/4k3/8/8/8/3QK3 w - - 0 1'),
  move("Mate in one: the king helps the queen.",'4k3/8/4K3/8/8/8/8/7Q w - - 0 1','mate'),
  move("Mate in one at the edge!",'7k/8/6K1/8/8/8/8/1Q6 w - - 0 1','mate'),
  playout("Now checkmate the king! Use your queen and king together.",'8/8/4k3/8/8/8/8/3QK3 w - - 0 1',maxMoves=20,hint="Shrink the box, don't give stalemate!"),
],teaches=['KQK']))
ids.append(L(u,'p1-ladder','Rook Ladder Mate','🧗',[
  talk("Two rooks can push the king to the edge like climbing a ladder.",'4k3/8/8/8/8/8/R7/1R2K3 w - - 0 1'),
  demo("One rook checks, the other blocks the next row. Step by step!",'8/8/8/4k3/8/8/R7/1R2K3 w - - 0 1',['a2a5','e5d6','b1b6','d6c7','b6h6','c7d7','a5a7','d7e8','h6h8']),
  move("Finish the ladder: checkmate!",'4k3/R7/8/8/8/8/8/1R2K3 w - - 0 1','mate'),
  playout("Climb the ladder and checkmate!",'8/8/8/3k4/8/8/8/RR2K3 w - - 0 1',maxMoves=16),
  move("Rook and king checkmate!",'4k3/8/4K3/8/8/8/8/7R w - - 0 1','mate'),
],teaches=['ladder','KRK']))
ids.append(L(u,'p1-opposition','King and Pawn: Opposition','🧍',[
  talk("A king and a pawn against a king. Your king must walk in front of the pawn to help it become a queen.",'4k3/8/4K3/4P3/8/8/8/8 w - - 0 1',marks=['e6']),
  talk("When two kings face each other with one square between them, that is the opposition. The king who must move has to step aside!",'4k3/8/4K3/8/8/8/8/8 b - - 0 1',arrows=[('e6','e8')]),
  quiz("The kings face each other with one square between. It is Black's turn. Who has the opposition?",['White','Black'],0,fen='8/8/3k4/8/3K4/8/8/8 b - - 0 1'),
  move("Take the opposition! Put your king right in front of the black king, one square between.",'8/8/4k3/8/8/4K3/4P3/8 w - - 0 1','uci',moves=['e3e4'],hint="Walk your king forward, in front of your pawn."),
  playout("Win this as White! Make a queen. Keep your king in front of the pawn.",'4k3/8/4K3/4P3/8/8/8/8 w - - 0 1','promote',maxMoves=12,hint="King first, pawn second."),
  playout("Win this as White too! Walk your king up first.",'4k3/8/8/8/8/4K3/4P3/8 w - - 0 1','promote',maxMoves=16,hint="King in front, then push."),
],teaches=['opposition','KPK']))
ids.append(L(u,'p1-gm-mates','Grandmaster Mates','🏆',[
  talk("Now let's play some moves from famous chess legends!"),
  gm('legal-1750',0,"Légal's trap! White can let the queen go. Which knight move?"),
  gm('legal-1750',1),gm('legal-1750',2),
  gm('reti-1910',0,"Réti found an amazing queen move. Can you see it?"),gm('reti-1910',1),gm('reti-1910',2),
  gm('opera-1858',3,"Morphy's Opera Game! Finish it with checkmate."),
],teaches=['legends']))
ids.append(L(u,'p1u3-check','Mastery Party!','🥳',[
  move("Checkmate!",'6k1/5ppp/8/8/8/8/8/3R2K1 w - - 0 1','mate'),
  move("Checkmate with the queen!",'k7/8/1K6/8/8/8/7Q/8 w - - 0 1','mate'),
  move("Escape the check!",put([('K','e1'),('q','e5'),('k','a8'),('P','d2'),('P','f2')]),'escape'),
  move("Take the free piece!",put([('K','g1'),('B','b2'),('r','h8'),('k','a8')]),'capture',target='h8'),
  quiz_state("What is this?",'7k/5Q2/6K1/8/8/8/8/8 b - - 0 1'),
  move("Make a queen!",put([('P','a7'),('K','g1'),('k','e5')]),'promote'),
  move("Castle short!",'r3k2r/pppppppp/8/8/8/8/PPPPPPPP/R3K2R w KQkq - 0 1','castle',side='K'),
  move("Capture en passant!",'4k3/8/8/4Pp2/8/8/8/4K3 w - f6 0 2','ep'),
  move("Checkmate with the rook!",'7k/8/7K/8/8/8/8/R7 w - - 0 1'.replace('7K','6K1'),'mate'),
  move("Find the mate!",'6k1/r4ppp/8/8/8/8/5PPP/1R4K1 w - - 0 1','mate'),
  game("Last one! Win a game against Sleepy Bot.",rung=0,kidColor=0),
],kind='mastery',passMark=0.8))
U(u,1,'Check & Checkmate','👑',ids,'#EF4444')

# ======================= PHASE 1 (cont.): the Polgár / Steps mate ladder =======================
u='p1u4'
L(u,'p1-m1-intro','Mate in 1 Pages','📖',[
  talk("Now we climb the checkmate ladder! Each page has 12 checkmate puzzles of one kind."),
  talk("Get 11 of 12 right, in time, on two different days, and the page is mastered. Then the next page opens!"),
  move("Let's warm up. Checkmate in one move!",'6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1','mate',hint="Use the back row."),
  move("Queen kiss! The queen mates right next to the king, guarded by her friend.",'7k/4Q3/6K1/8/8/8/8/8 w - - 0 1','mate',hint="Put the queen next to the king, where your king guards her."),
],teaches=['mate pages'])
U(u,1,'Checkmate Ladder: Mate in 1','📖',['p1-m1-intro'],'#8B5CF6'); units[-1]['pages']='m1'
u='p1u5'
L(u,'p1-m2-intro','Think First! Mate in 2','🤔',[
  talk("Mate in 2 means two moves. Grandmasters think before they touch a piece!"),
  talk("On these pages the board is locked for a few seconds. Look for checks, captures and threats. Then show your whole plan."),
  talk("First you show your move, then guess Black's reply. Then the bot shows if you were right!"),
  line("Try it! Check on the back row, Black blocks with the rook, then take it: checkmate!",'6k1/5ppp/3r4/8/8/8/8/R5K1 w - - 0 1',['a1a8','d6d8','a8d8'],hint="Rook to the back row first."),
],teaches=['think first'])
U(u,1,'Checkmate Ladder: Mate in 2','🧗',['p1-m2-intro'],'#EC4899'); units[-1]['pages']='m2'
u='p1u6'
L(u,'p1-m3-intro','Mate in 3','🏔️',[
  talk("The top of the ladder: mate in 3! Check, check, mate is a great plan."),
  talk("Remember: look first, then move. Forcing moves first: checks, captures, threats."),
],teaches=['mate in 3'])
U(u,1,'Checkmate Ladder: Mate in 3','🏔️',['p1-m3-intro'],'#14B8A6'); units[-1]['pages']='m3'

# ======================= PHASE 2: Openings (attacking first) =======================
u='p2u1'; ids=[]
IT='r1bqkbnr/pppp1ppp/2n5/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R b KQkq - 3 3'
ids.append(L(u,'p2-centre','Grab the Centre','🎯',[
  talk("The four middle squares are the centre. Pieces in the centre are strong!",chess.STARTING_FEN,marks=['d4','e4','d5','e5']),
  demo("A great first move: the king's pawn two squares. It grabs the centre and opens doors.",chess.STARTING_FEN,['e2e4']),
  move("Play a strong first move! Push a centre pawn two squares.",chess.STARTING_FEN,'uci',moves=['e2e4','d2d4'],hint="Try the e-pawn or the d-pawn."),
  move("Black copied you. Now bring out a knight toward the centre!",'rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2','uci',moves=['g1f3','b1c3']),
  quiz("Where are the strongest squares?",['The corners','The centre','The edges'],1),
],teaches=['centre']))
ids.append(L(u,'p2-develop','Wake Up Your Pieces','⏰',[
  talk("Bring out your knights and bishops early. Sleepy pieces can't help!",chess.STARTING_FEN,marks=['b1','g1','c1','f1']),
  talk("Knights first, then bishops. Don't move the same piece twice.",chess.STARTING_FEN),
  line("Play the start of the Italian Game! Pawn, knight, bishop.",chess.STARTING_FEN,['e2e4','e7e5','g1f3','b8c6','f1c4']),
  move("Which piece should come out next? Wake up a sleepy one!",'r1bqk1nr/pppp1ppp/2n5/2b1p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4','uci',moves=['b1c3','e1g1','d2d3','c2c3']),
  quiz("Should you move the same piece again and again?",['Yes','No'],1),
],teaches=['development']))
ids.append(L(u,'p2-castle-early','Castle Early','🏰',[
  talk("Castle early to keep your king safe, and to bring your rook into the game.",'r1bqk2r/pppp1ppp/2n2n2/2b1p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4'),
  move("Your king is still in the middle. Castle now!",'r1bqk2r/pppp1ppp/2n2n2/2b1p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4','castle'),
  move("Clear the way and castle soon! Which bishop move gets ready?",'rnbqkb1r/pppp1ppp/5n2/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq - 2 3','uci',moves=['f1c4','f1b5','f1e2','f1d3']),
  quiz("Why do we castle?",['To keep the king safe','To win a pawn'],0),
],teaches=['castling']))
ids.append(L(u,'p2-queen-early','Don\'t Rush the Queen','🐢',[
  talk("If your queen comes out too early, enemy pieces chase her and win time.",'rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2'),
  demo("Watch: the queen comes out, and Black's knight chases her away.",'rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2',['d1h5','b8c6','h5f3','g8f6']),
  talk("Scholar's Mate is a trick that attacks f7 with the queen and bishop. Let's learn to stop it!",'r1bqkbnr/pppp1ppp/2n5/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR b KQkq - 3 3',arrows=[('h5','f7'),('c4','f7')]),
  move("You are Black. White wants Queen takes f7, checkmate! Stop it with your queen.",'r1bqkbnr/pppp1ppp/2n5/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR b KQkq - 3 3','uci',moves=['d8e7','d8f6'],hint="Guard f7 with your queen."),
  move("Black again! The queen attacks your e5 pawn. Protect it!",'rnbqkbnr/pppp1ppp/8/4p2Q/4P3/8/PPPP1PPP/RNB1KBNR b KQkq - 1 2','uci',moves=['b8c6','d7d6']),
  quiz("Should the queen come out on move 2?",['Yes, always','Usually not'],1),
],teaches=['queen safety']))
ids.append(L(u,'p2-italian','The Italian Game','🍕',[
  talk("Our attacking opening is the Italian Game. The bishop aims at f7, the weak spot next to Black's king.",IT,arrows=[('c4','f7')]),
  line("Play the Italian Game from the start!",chess.STARTING_FEN,['e2e4','e7e5','g1f3','b8c6','f1c4','f8c5','c2c3','g8f6','d2d4']),
  move("Black played bishop to c5. Castle and get ready to attack!",'r1bqk1nr/pppp1ppp/2n5/2b1p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4','uci',moves=['e1g1','c2c3','d2d3','b1c3']),
  gm('legal-1750',0,"Here is a famous Italian-style trap. Let the queen go!"),
  quiz("In the Italian Game, the bishop goes to...",['c4','b5','e2'],0),
],teaches=['italian']))
ids.append(L(u,'p2-opera','The Opera Game','🎭',[
  talk("Morphy's Opera Game shows every opening rule: centre, fast pieces, castle, attack!"),
  gm('opera-1858',0,"Morphy wants to open the lines to the king. Which piece does he give?"),
  gm('opera-1858',1),gm('opera-1858',2),gm('opera-1858',3),
  quiz("What did Morphy do well?",['Brought out pieces fast','Moved only pawns'],0),
],teaches=['legends']))
ids.append(L(u,'p2u1-check','Opening Test','🎉',[
  move("Play a strong first move!",chess.STARTING_FEN,'uci',moves=['e2e4','d2d4']),
  move("Bring out a knight!",'rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2','uci',moves=['g1f3','b1c3']),
  move("Castle!",'r1bqk2r/pppp1ppp/2n2n2/2b1p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4','castle'),
  move("Stop Scholar's Mate!",'r1bqkbnr/pppp1ppp/2n5/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR b KQkq - 3 3','uci',moves=['d8e7','d8f6','g7g6']),
  quiz("Where are the strongest squares?",['The centre','The corners'],0),
],kind='mastery',passMark=0.8))
U(u,2,'Opening Rules & the Italian','🍕',ids,'#10B981')

phases=[dict(id=1,title='Recap & Superpowers',emoji='🌟',units=['p1u1','p1u2','p1u3','p1u4','p1u5','p1u6']),
        dict(id=2,title='Openings',emoji='🚀',units=['p2u1'],comingSoon=['Gambits (King\'s & Evans)','Scotch Game','Defending as Black: Caro-Kann','Closed games: Queen\'s Gambit & London']),
        dict(id=3,title='Middlegame',emoji='⚔️',units=[],comingSoon=['Forks','Pins & skewers','Discovered attacks','Attack the king','Plans & pawns']),
        dict(id=4,title='Endgames',emoji='🏁',units=[],comingSoon=['Square rule & key squares','Rook endgames: Lucena & Philidor','Minor-piece endings']),
        dict(id=5,title='Tournament',emoji='🏆',units=[],comingSoon=['Notation','Using a clock','Good sportsmanship'])]
out=os.path.join(ROOT,'app/src/main/assets/content'); os.makedirs(out,exist_ok=True)
# ======================= Session play-outs (not on the map) =======================
# Step 4 of the standard session: "win this as White" against full-strength Stockfish, by phase.
L('practice','practice-playouts-1','Win This!','🏁',[
  playout("Win this as White! Make a queen. King in front of the pawn!",'4k3/8/4K3/4P3/8/8/8/8 w - - 0 1','promote',maxMoves=12,hint="King first, pawn second."),
  playout("Win this as White! Walk your king up and make a queen.",'8/8/8/4k3/8/8/4PK2/8 w - - 0 1','promote',maxMoves=20,hint="Keep your king in front of the pawn."),
  playout("Win this as White! Walk your king up first.",'4k3/8/8/8/8/4K3/4P3/8 w - - 0 1','promote',maxMoves=16,hint="King in front, then push."),
  playout("Checkmate with the queen and king! Push the king to the edge.",'8/8/8/3k4/8/8/7Q/4K3 w - - 0 1','mate',maxMoves=20,hint="Make a box around the king with your queen, then bring your king."),
  playout("Checkmate with two rooks! Roll the king to the edge.",'8/8/3k4/8/8/8/8/R3K2R w - - 0 1','mate',maxMoves=16,hint="Rooks take turns: one checks, one guards the row."),
  playout("Checkmate with the rook and king! Use the box.",'8/8/8/4k3/8/8/8/R3K3 w - - 0 1','mate',maxMoves=30,hint="Bring your king close, then check with the rook."),
],kind='practice')

json.dump(dict(version=1,phases=phases,units=units,lessons=lessons),open(os.path.join(out,'lessons.json'),'w'),indent=1,ensure_ascii=False)
print(len(units),'units',len(lessons),'lessons',sum(len(l['steps']) for l in lessons),'steps')
