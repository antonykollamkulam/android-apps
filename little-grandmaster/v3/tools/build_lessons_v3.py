"""v3.0: adds the Islands 2b-5 lessons to lessons.json (additive only).
Every move task is checked with python-chess and Stockfish: the accept list is either the exact moves the coach asks
for (each checked not to be a blunder) or every move Stockfish rates as good as the intended one, filtered to what the
coach asked for ("a king move", "a rook move to the 4th row"). Mate tasks list every mate. Run with --write to save."""
import chess, chess.engine, json, os, sys
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
LJ = os.path.join(ROOT, 'app/src/main/assets/content/lessons.json')
SF = os.environ.get('STOCKFISH', '/opt/tools/sf/stockfish/stockfish-linux-x86-64-universal')
eng = chess.engine.SimpleEngine.popen_uci(SF)
eng.configure({'Threads': 4, 'Hash': 256})
REPORT = []
FAILS = []
START = chess.STARTING_FEN

def after(fen, *sans):
    b = chess.Board(fen)
    for s in sans: b.push_san(s)
    return b.fen()

def scores(b, depth=14):
    n = b.legal_moves.count()
    infos = eng.analyse(b, chess.engine.Limit(depth=depth), multipv=n)
    return {i['pv'][0].uci(): i['score'].pov(b.turn).score(mate_score=10000) for i in infos}

def talk(say, fen=None, marks=None, arrows=None):
    s = {"type": "talk", "say": say}
    if fen: s["fen"] = fen
    if marks: s["marks"] = marks
    if arrows: s["arrows"] = [[a[:2], a[2:]] for a in arrows]
    return s

def demo(say, fen, sans):
    b = chess.Board(fen); ms = []
    for x in sans: m = b.parse_san(x); ms.append(m.uci()); b.push(m)
    return {"type": "demo", "say": say, "fen": fen, "moves": ms}

def quiz(say, options, answer=0, fen=None):
    s = {"type": "quiz", "say": say, "options": options, "answer": answer}
    if fen: s["fen"] = fen
    return s

def tap(say, fen, hero, answer):
    return {"type": "tap", "say": say, "fen": fen, "hero": hero, "answer": answer}

def playout(*a, **k):
    try: return _playout(*a, **k)
    except Exception as e:
        FAILS.append(f'PLAYOUT: {e}'); return {}

def _playout(say, fen, goal, maxMoves, hint=None, rung=None):
    s = {"type": "playout", "say": say, "fen": fen, "goal": goal, "maxMoves": maxMoves}
    if hint: s["hint"] = hint
    if rung is not None: s["rung"] = rung; s["opponent"] = "ladder"
    b = chess.Board(fen); assert b.is_valid(), fen
    v = eng.analyse(b, chess.engine.Limit(depth=18))['score'].pov(b.turn).score(mate_score=100000)
    REPORT.append(f"PLAYOUT {goal} rung={rung} eval={v} :: {say}")
    if rung is None: assert v >= (1000 if goal == 'mate' else 500), (say, v)
    else: assert v >= -100, (say, v)
    return s

def move(*a, **k):
    try: return _move(*a, **k)
    except Exception as e:
        FAILS.append(f'MOVE: {e}'); return {'type': 'move', 'say': a[0], 'fen': a[1], 'goal': 'uci', 'accept': []}

def _move(say, fen, sans, mode='exact', goal='uci', filt=None, hint=None, praise=None, tol=60, maxacc=6, hero=None):
    """mode exact: accept exactly [sans]; best: every move within tol of the best, filtered by filt(board, move);
    hold: every filtered move that keeps the result (>= best - tol); mate: every mate in one."""
    b = chess.Board(fen); assert b.is_valid(), (say, fen)
    want = [b.parse_san(x).uci() for x in sans]
    if mode == 'mate':
        acc = []
        for m in b.legal_moves:
            b.push(m); 
            if b.is_checkmate(): acc.append(m.uci())
            b.pop()
        assert set(want) <= set(acc) and acc, (say, want, acc); goal = 'mate'
    else:
        sc = scores(b); best = max(sc.values())
        if mode == 'exact':
            acc = want
            for u in acc:
                assert not (best - sc[u] > 150 and sc[u] < -100), (say, u, sc[u], best)
        else:
            ok = lambda u: (filt is None or filt(b, chess.Move.from_uci(u)))
            acc = sorted([u for u, v in sc.items() if v >= best - tol and ok(u)], key=lambda u: -sc[u])
            for u in want: assert u in acc, (say, u, sc[u], best, sorted(sc.items(), key=lambda kv: -kv[1])[:6])
            assert len(acc) <= maxacc, (say, acc)
            others = sorted([(v, u) for u, v in sc.items() if u not in acc], reverse=True)[:3]
            REPORT.append(f"  next-best outside accept: {others}")
        REPORT.append(f"MOVE {mode} best={best} acc={[(u, sc[u]) for u in acc]} :: {say}")
    s = {"type": "move", "say": say, "fen": fen, "goal": goal, "accept": acc}
    if hint: s["hint"] = hint
    if praise: s["praise"] = praise
    if hero: s["heroSquare"] = hero
    return s

king_move = lambda b, m: b.piece_type_at(m.from_square) == chess.KING
rook_move = lambda b, m: b.piece_type_at(m.from_square) == chess.ROOK
queen_move = lambda b, m: b.piece_type_at(m.from_square) == chess.QUEEN
bishop_move = lambda b, m: b.piece_type_at(m.from_square) == chess.BISHOP
pawn_move = lambda b, m: b.piece_type_at(m.from_square) == chess.PAWN
capture = lambda b, m: b.is_capture(m)
def to_rank(r): return lambda b, m: chess.square_rank(m.to_square) == r - 1
def both(*fs): return lambda b, m: all(f(b, m) for f in fs)

# ------------------------------------------------------------------ positions
SCOTCH3 = after(START, 'e4', 'e5', 'Nf3', 'Nc6')
SCOTCH4 = after(SCOTCH3, 'd4')
SCOTCH4w = after(SCOTCH4, 'exd4')
SCOTCH5 = after(SCOTCH4w, 'Nxd4', 'Bc5')
ITAL4 = after(START, 'e4', 'e5', 'Nf3', 'Nc6', 'Bc4', 'Bc5')
EVANS5 = after(ITAL4, 'b4', 'Bxb4')
KG2 = after(START, 'e4', 'e5', 'f4')
KG3 = after(KG2, 'exf4')
E4 = after(START, 'e4')
CARO2 = after(E4, 'c6', 'd4')
CARO3A = after(CARO2, 'd5', 'e5')
CARO4 = after(CARO2, 'd5', 'Nc3', 'dxe4', 'Nxe4')
D4D5 = after(START, 'd4', 'd5')
QG2 = after(D4D5, 'c4')
LON3 = after(D4D5, 'Nf3', 'Nf6')
LON4 = after(LON3, 'Bf4', 'e6')
SCHOLAR = 'r1bqkb1r/pppp1ppp/2n2n2/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR w KQkq - 4 4'
CASTLE_POS = 'r1bqk2r/pppp1ppp/2n2n2/2b1p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4'
LUCENA = '4K3/4P1k1/8/8/8/8/3r4/5R2 w - - 0 1'
LUCENA2 = after(LUCENA, 'Rg1+', 'Kh7')
PHIL1 = '1r2k3/R7/8/4K3/4P3/8/8/8 b - - 0 1'
PHIL2 = '4k3/R7/1r2P3/4K3/8/8/8/8 b - - 0 1'

U = []   # units
LS = []  # lessons
def lesson(lid, unit, title, emoji, steps, teaches, kind='lesson'):
    l = {"id": lid, "unit": unit, "title": title, "emoji": emoji, "kind": kind, "steps": steps, "teaches": teaches}
    if kind == 'mastery': l["pass"] = 0.8
    LS.append(l); return lid

# ================= Island 2: Opening Adventures (Gambits, Scotch, Caro-Kann, Queen's Gambit & London)
u = 'p2u2'
U.append({"id": u, "phase": 2, "title": "Opening Adventures", "emoji": "🗺️", "color": "#0EA5E9", "lessons": [
 lesson('p2-scotch', u, 'The Scotch Game', '🏴', [
  talk("The Scotch Game is a fast fight for the middle. On move three, White pushes the d-pawn two squares!", SCOTCH3, arrows=['d2d4']),
  move("Push your d-pawn two squares to hit the centre!", SCOTCH3, ['d4'], hint="The pawn in front of your queen."),
  move("Black took your pawn. Take it back with your knight!", SCOTCH4w, ['Nxd4']),
  demo("Look! Your knight sits right in the middle now. Black brings a bishop to poke it.", SCOTCH4w, ['Nxd4', 'Bc5']),
  move("Your knight is attacked. Keep it safe!", SCOTCH5, ['Be3'], mode='best', tol=45, hint="Guard it, or move it away."),
  quiz("In the Scotch Game, which pawn does White push on move three?", ["The d-pawn", "The h-pawn", "The a-pawn"]),
 ], ['scotch', 'centre', 'development', 'opening']),
 lesson('p2-gambit', u, 'Gambits: Give a Pawn', '🎁', [
  talk("A gambit gives away a pawn to get your pieces out fast. It's a trade: one pawn for speed!", KG2, marks=['f4']),
  move("This is the King's Gambit. Black took your pawn. Bring out your king's knight to stop a queen check!", KG3, ['Nf3']),
  talk("The Evans Gambit starts from the Italian Game. White offers the b-pawn to chase the bishop.", ITAL4, arrows=['b2b4']),
  move("Offer the pawn! Push your b-pawn two squares.", ITAL4, ['b4']),
  move("Black grabbed it. Now push your c-pawn one square to chase the bishop and build a big centre!", EVANS5, ['c3']),
  demo("See how it goes: the bishop runs, and White's d-pawn joins the middle.", EVANS5, ['c3', 'Ba5', 'd4']),
  quiz("What do you get for a gambit pawn?", ["Fast pieces and an attack", "Nothing at all", "An extra queen"]),
 ], ['gambit', 'development', 'king attack', 'opening']),
 lesson('p2-caro', u, 'Caro-Kann for Black', '🛡️', [
  talk("When White plays e4, Black can push the c-pawn one square. It gets ready to help the d-pawn fight for the centre!", after(E4, 'c6'), marks=['c6', 'd5']),
  move("You are Black. White played e4. Push your c-pawn one square!", E4, ['c6']),
  move("White grabbed the centre with d4. Now push your d-pawn two squares!", CARO2, ['d5']),
  move("White pushed past. Bring your light bishop out before your pawns lock it in!", CARO3A, ['Bf5']),
  move("White's knight jumped to the middle. Chase it with your bishop!", CARO4, ['Bf5']),
  quiz("In the Caro-Kann, which pawn helps the d-pawn?", ["The c-pawn", "The h-pawn", "The g-pawn"]),
 ], ['caro-kann', 'centre', 'development', 'opening']),
 lesson('p2-qgambit', u, "Queen's Gambit & London", '👸', [
  talk("Some games start with the queen's pawn. In the Queen's Gambit, White pushes d4 and then c4 to attack the centre.", QG2, arrows=['c4d5']),
  move("Black pushed d5. Offer your c-pawn: push it two squares!", D4D5, ['c4']),
  move("Now you are Black. Guard your d-pawn with a pawn!", QG2, ['e6', 'c6']),
  talk("The London is a calm, strong plan. The dark bishop comes out early, then the pawns make a triangle.", LON4, marks=['f4', 'e3', 'd4']),
  move("Bring your dark bishop out to f4!", LON3, ['Bf4']),
  move("Build the pawn triangle. Push your e-pawn one square!", LON4, ['e3']),
  quiz("In the Queen's Gambit, which pawn does White offer?", ["The c-pawn", "The f-pawn", "The h-pawn"]),
 ], ['queen\'s gambit', 'london', 'centre', 'opening']),
 lesson('p2u2-check', u, 'Opening Adventures Test', '🎉', [
  move("Scotch time! Push the d-pawn two squares.", SCOTCH3, ['d4']),
  move("Evans time! Offer your b-pawn.", ITAL4, ['b4']),
  move("You are Black. Answer e4 the Caro-Kann way!", E4, ['c6']),
  move("London time! Bring the dark bishop to f4.", LON3, ['Bf4']),
  move("Queen's Gambit! Push the c-pawn two squares.", D4D5, ['c4']),
  quiz("Why do players play a gambit?", ["To get pieces out fast", "To lose on purpose", "To end the game"]),
 ], ['opening'], kind='mastery'),
]})

# ================= Island 3a: Tactic Tricks
u = 'p3u1'
U.append({"id": u, "phase": 3, "title": "Tactic Tricks", "emoji": "🎯", "color": "#8B5CF6", "lessons": [
 lesson('p3-fork', u, 'Forks', '🍴', [
  talk("A fork is one piece attacking two things at once. The other side can only save one!", 'r3k3/2N5/8/8/8/8/8/4K3 b - - 0 1', marks=['a8', 'e8']),
  move("Find the knight fork! Check the king and hit the rook together.", 'r3k3/8/8/3N4/8/8/6PP/4K3 w - - 0 1', ['Nc7+'], mode='best', goal='check', hint="Knights jump in an L."),
  move("Pawns can fork too! Push your pawn to hit both black pieces.", '6k1/8/8/3n1r2/8/4P3/6PP/R6K w - - 0 1', ['e4'], mode='exact', hint="The pawn attacks the two squares in front of it, on the diagonals."),
  move("The queen loves forks! Check the king and attack the rook at the same time.", 'r5k1/6pp/8/8/8/8/6PP/3Q2K1 w - - 0 1', ['Qd5+'], mode='best', goal='check'),
  move("A royal fork! Jump with check and attack the queen.", '2q3k1/5ppp/8/3N4/8/8/5PPP/6K1 w - - 0 1', ['Ne7+'], mode='best', goal='check'),
  quiz("A fork attacks how many things?", ["Two or more", "Only one", "None"]),
 ], ['fork', 'tactics']),
 lesson('p3-pin', u, 'Pins', '📌', [
  talk("A pin is when a piece can't move, because something bigger is hiding behind it.", '4k3/8/2n5/1B6/8/8/8/4K3 w - - 0 1', arrows=['b5e8']),
  move("Pin the queen to the king with your bishop! Your pawn guards the bishop.", '6k1/6pp/8/3q4/8/1P6/4BPPP/6K1 w - - 0 1', ['Bc4'], mode='exact', hint="Line up the queen and the king on one diagonal."),
  move("The knight is pinned, so it can't run. Attack it with your pawn!", '4k3/8/2n5/1B6/3P4/8/8/4K3 w - - 0 1', ['d5'], mode='exact'),
  move("Pin with the rook! Line it up with the queen and the king. Your king guards the rook.", '4k3/8/8/8/4q3/8/5KPP/R7 w - - 0 1', ['Re1'], mode='best'),
  quiz("Why can't a pinned piece move?", ["Something bigger is behind it", "It is sleeping", "It is too slow"]),
 ], ['pin', 'tactics']),
 lesson('p3-skewer', u, 'Skewers', '🍢', [
  talk("A skewer is a pin turned around. The big piece is in front. When it moves away, you take the piece behind!", '7r/8/8/4k3/8/8/8/B3K3 b - - 0 1', marks=['e5', 'h8'], arrows=['a1h8']),
  move("Check the king with your bishop, and win the rook behind it!", '6r1/8/8/3k4/8/8/6P1/3B3K w - - 0 1', ['Bb3+'], mode='best', goal='check'),
  move("Skewer with the rook! Check the king, so the queen behind it is lost.", '3q4/8/8/8/3k4/8/8/K6R w - - 0 1', ['Rd1+'], mode='best', goal='check'),
  quiz("In a skewer, which piece is in front?", ["The bigger piece", "The smaller piece", "No piece"]),
 ], ['skewer', 'tactics']),
 lesson('p3-discover', u, 'Surprise Attacks', '🎁', [
  talk("When one piece moves out of the way, the piece behind it attacks. That's a surprise attack!", '4k3/8/8/8/4N3/8/8/4R2K w - - 0 1', arrows=['e1e8']),
  move("Move your knight out of the rook's way, and grab the queen with check!", '4k3/8/8/2q5/4N3/8/8/4R2K w - - 0 1', ['Nxc5+'], mode='best', goal='check'),
  move("Double check! Move the knight so it checks too. Both pieces check at once, and it's checkmate!", '3qkb2/3p1p2/8/8/4N3/8/8/4R1K1 w - - 0 1', ['Nd6#'], mode='mate'),
  quiz("In a surprise attack, who attacks?", ["The piece behind", "Nobody", "Only the king"]),
 ], ['discovered attack', 'double check', 'tactics']),
 lesson('p3u1-check', u, 'Tactic Tricks Test', '🎉', [
  move("Find the fork!", 'r3k3/8/8/1N6/8/8/6PP/4K3 w - - 0 1', ['Nc7+'], mode='best', goal='check'),
  move("Pin and win the queen!", '7k/7p/5q2/8/8/2P5/5BPP/6K1 w - - 0 1', ['Bd4'], mode='exact'),
  move("Skewer the king and win the queen!", 'q7/8/8/8/k7/8/7K/7R w - - 0 1', ['Ra1+'], mode='best', goal='check'),
  move("Surprise! Move the knight with check, and hit the queen.", '4k3/8/8/1q6/8/8/4N3/4R2K w - - 0 1', ['Nc3+'], mode='best', goal='check'),
  move("Royal fork! Jump with check and hit the queen.", '2q1k3/8/8/1N6/8/8/5PP1/4K3 w - - 0 1', ['Nd6+'], mode='best', goal='check'),
  quiz("A pin, a fork and a skewer are all…", ["Tactics", "Openings", "Clocks"]),
 ], ['tactics'], kind='mastery'),
]})

# ================= Island 3b: Attack & Plans
u = 'p3u2'
U.append({"id": u, "phase": 3, "title": "Attack & Plans", "emoji": "🔥", "color": "#EF4444", "lessons": [
 lesson('p3-attack', u, 'Attack the King', '⚔️', [
  talk("When the enemy king has few defenders, bring more pieces to attack! Count your attackers and his defenders.", '5rk1/5pp1/8/6N1/8/3Q4/5PPP/6K1 w - - 0 1', arrows=['d3h7', 'g5h7']),
  move("Team up! The queen and knight together give checkmate.", '5rk1/5pp1/8/6N1/8/3Q4/5PPP/6K1 w - - 0 1', ['Qh7#'], mode='mate'),
  move("The bishop helps the queen. Find checkmate!", '5rk1/5pp1/8/7Q/8/3B4/5PPP/6K1 w - - 0 1', ['Qh7#'], mode='mate'),
  move("The rook is ready on the open file. Checkmate on the back row!", '6k1/5ppp/8/8/8/8/5PPP/3R2K1 w - - 0 1', ['Rd8#'], mode='mate'),
  quiz("Before you attack the king, what do you count?", ["Attackers and defenders", "Shoes", "Clouds"]),
 ], ['king attack', 'checkmate', 'sacrifice', 'attack']),
 lesson('p3-open-file', u, 'Rooks Love Open Files', '🛣️', [
  talk("A file with no pawns is an open file. Rooks love open files, because they can zoom all the way up!", 'r5k1/ppp2ppp/4p3/8/8/4P3/PPP2PPP/5RK1 w - - 0 1', arrows=['d1d8']),
  move("Put your rook on the open file!", 'r5k1/ppp2ppp/4p3/8/8/4P3/PPP2PPP/5RK1 w - - 0 1', ['Rd1']),
  move("Zoom to the 7th row! Up there, the rook can eat pawns.", '6k1/ppp2ppp/4p3/8/8/4P3/PPP2PPP/3R2K1 w - - 0 1', ['Rd7']),
  move("Now gobble a pawn on the 7th row!", '6k1/pppR1pp1/4p2p/8/8/4P3/PPP2PPP/6K1 w - - 0 1', ['Rxc7'], mode='best', filt=capture, goal='capture'),
  quiz("Where do rooks love to be?", ["On open files", "Behind closed doors", "In the corner forever"]),
 ], ['open file', 'rook on the 7th', 'rook']),
 lesson('p3-passed', u, 'Passed Pawns', '🏃', [
  talk("A passed pawn has no enemy pawns in front of it, or next to it. Only pieces can stop it. Push it!", '4k3/pp4pp/8/8/3P4/8/PP4PP/4K3 w - - 0 1', marks=['d4'], arrows=['d4d8']),
  quiz("Which white pawn is passed?", ["The d-pawn", "The a-pawn", "The h-pawn"], fen='4k3/pp4pp/8/8/3P4/8/PP4PP/4K3 w - - 0 1'),
  move("Push your passed pawn!", '7k/pp4pp/8/8/3P4/8/PP4PP/4K3 w - - 0 1', ['d5']),
  move("Rooks belong behind passed pawns. Put your rook behind it!", '6k1/pp4pp/8/3P4/8/8/PP4PP/R5K1 w - - 0 1', ['Rd1']),
  playout("Run, pawn, run! Push your passed pawn and make a queen.", '8/5kpp/8/P7/8/8/6PP/6K1 w - - 0 1', 'promote', 10, hint="The black king is too far away. Push!"),
 ], ['passed pawn', 'promotion', 'plans', 'pawn']),
 lesson('p3-defend', u, 'Defend Like a Hero', '🦸', [
  talk("Before every move, ask: what does my opponent want? If something is attacked, save it!"),
  move("The pawn attacks your rook. Move the rook to a safe square!", '6k1/8/8/4p3/3R4/8/8/6K1 w - - 0 1', ['Rd8+'], mode='best', filt=rook_move, tol=120, maxacc=14),
  move("The knight attacks your queen. The best defence is to capture it!", '1r2k3/8/8/8/3Q4/5n2/6P1/7K w - - 0 1', ['gxf3'], mode='exact'),
  move("Black wants rook to a1, checkmate! Push a pawn to make an escape square for your king.", 'r5k1/5ppp/8/8/3N4/8/5PPP/6K1 w - - 0 1', ['h3'], mode='best', filt=pawn_move, tol=80),
  quiz("What should you ask before every move?", ["What does my opponent want?", "What's for lunch?", "Where is my sock?"]),
 ], ['defence', 'threat', 'hanging pieces']),
 lesson('p3u2-check', u, 'Attack & Plans Test', '🎉', [
  move("Checkmate with the queen and knight!", '5rk1/5pp1/8/6N1/8/3Q4/5PPP/6K1 w - - 0 1', ['Qh7#'], mode='mate'),
  move("Put your rook on the open file!", 'r5k1/ppp2ppp/4p3/8/8/4P3/PPP2PPP/5RK1 w - - 0 1', ['Rd1']),
  move("Push your passed pawn!", '7k/pp4pp/8/8/3P4/8/PP4PP/4K3 w - - 0 1', ['d5']),
  move("The knight attacks your queen. Capture it!", '1r2k3/8/8/8/3Q4/5n2/6P1/7K w - - 0 1', ['gxf3'], mode='exact'),
  quiz("A passed pawn has no enemy pawns…", ["In front of it or next to it", "Anywhere on the board", "On the moon"]),
 ], ['plans'], kind='mastery'),
]})

# ================= Island 4a: Pawn Endings
u = 'p4u1'
SQ_YES = '8/8/8/5k2/1P6/8/8/7K b - - 0 1'
SQ_NO = '8/8/8/7k/1P6/8/8/K7 b - - 0 1'
U.append({"id": u, "phase": 4, "title": "Pawn Endings", "emoji": "♟️", "color": "#F59E0B", "lessons": [
 lesson('p4-square', u, 'The Square Rule', '⬛', [
  talk("Can the king catch the pawn? Draw a box from the pawn up to the last row. If the king can step into the box, he catches it!", SQ_YES, marks=['b4', 'f4', 'f8', 'b8']),
  quiz("Black to move. Can the black king step into the box and catch the pawn?", ["Yes", "No"], 0, fen=SQ_YES),
  quiz("Black to move. Can this king catch the pawn?", ["Yes", "No"], 1, fen=SQ_NO),
  move("You are Black. Step into the box to catch the pawn!", SQ_YES, ['Ke5'], mode='best', filt=king_move, tol=50),
  playout("Now you are the pawn! The king is outside the box. Run and make a queen.", '8/8/8/1P6/8/7k/8/K7 w - - 0 1', 'promote', 6, hint="Just push the pawn every move."),
 ], ['square rule', 'pawn race', 'KPK', 'endgame']),
 lesson('p4-keysq', u, 'Key Squares', '🔑', [
  talk("Key squares are two rows in front of the pawn. If your king stands on one, the pawn will become a queen!", '7k/8/8/8/4P3/8/8/4K3 w - - 0 1', marks=['d6', 'e6', 'f6']),
  move("Walk your king up to a key square in front of your pawn!", '8/4k3/8/8/3K4/4P3/8/8 w - - 0 1', ['Ke5'], mode='best', filt=both(king_move, to_rank(5)), tol=150),
  playout("Win this as White! King first, then the pawn.", '8/8/3k4/8/3K4/8/3P4/8 w - - 0 1', 'promote', 16, hint="Get your king in front of the pawn."),
  quiz("Where are the key squares?", ["Two rows in front of the pawn", "In the corners", "Behind the pawn"]),
 ], ['key squares', 'opposition', 'KPK', 'endgame']),
 lesson('p4-active-king', u, 'Active King', '👑', [
  talk("In the endgame the king is a fighter! Bring him to the middle so he can help.", '8/5kpp/8/8/8/8/5PPP/6K1 w - - 0 1', arrows=['g1e3']),
  move("March your king toward the middle!", '8/5kpp/8/8/8/8/5PPP/6K1 w - - 0 1', ['Kf1']),
  move("Your king can eat a pawn. Go and get it!", '8/6k1/8/3p4/4K3/8/6P1/8 w - - 0 1', ['Kxd5'], mode='exact'),
  playout("Win this as White! Your king eats the black pawn, then helps make a queen.", '8/8/8/k2p4/4K3/8/6P1/8 w - - 0 1', 'promote', 20, hint="Push your g-pawn when the black king is busy."),
 ], ['active king', 'king', 'endgame']),
 lesson('p4u1-check', u, 'Pawn Endings Test', '🎉', [
  quiz("Black to move. Can the black king catch the pawn?", ["Yes", "No"], 0, fen=SQ_YES),
  move("Walk your king to a key square!", '8/4k3/8/8/3K4/4P3/8/8 w - - 0 1', ['Ke5'], mode='best', filt=both(king_move, to_rank(5)), tol=150),
  move("Eat the pawn with your king!", '8/6k1/8/3p4/4K3/8/6P1/8 w - - 0 1', ['Kxd5'], mode='exact'),
  quiz("In the endgame, the king should be…", ["Active, in the middle", "Hiding in the corner", "Asleep"]),
 ], ['endgame'], kind='mastery'),
]})

# ================= Island 4b: Rook & Minor Endings
u = 'p4u2'
U.append({"id": u, "phase": 4, "title": "Rook & Minor Endings", "emoji": "🌉", "color": "#14B8A6", "lessons": [
 lesson('p4-lucena', u, 'Lucena: Build a Bridge', '🌉', [
  talk("This is the Lucena. Your king hides in front of your pawn, but rook checks keep him stuck. Build a bridge with your rook!", LUCENA, marks=['e8', 'e7']),
  move("First, check the black king to push him away!", LUCENA, ['Rg1+'], mode='best', filt=lambda b, m: b.gives_check(m) and rook_move(b, m), tol=300),
  move("Now build the bridge: put your rook on the 4th row!", LUCENA2, ['Rg4'], mode='best', filt=both(rook_move, to_rank(4)), tol=300),
  playout("Walk your king out, and block the checks with your rook bridge. Make a queen!", after(LUCENA2, 'Rg4', 'Rd1'), 'promote', 14, hint="King out, then rook to the middle to block."),
 ], ['lucena', 'rook endgame', 'endgame']),
 lesson('p4-philidor', u, 'Philidor: Hold the Draw', '🧱', [
  talk("This is the Philidor. You are Black, with less. Keep your rook on the 6th row, so the white king can't come closer.", PHIL1, arrows=['b8b6']),
  move("You are Black. Put your rook on the 6th row!", PHIL1, ['Rb6'], mode='best', filt=both(rook_move, to_rank(6)), tol=80),
  move("The pawn came up to the 6th row. Now drop your rook down, so it can check from behind!", PHIL2, ['Rb1'], mode='best', filt=both(rook_move, lambda b, m: chess.square_rank(m.to_square) <= 1), tol=80),
  quiz("In the Philidor, where does your rook wait first?", ["On the 6th row", "Next to my king", "In a corner"]),
 ], ['philidor', 'rook endgame', 'defence', 'endgame']),
 lesson('p4-minor', u, 'Bishop & Knight Endings', '🐴', [
  talk("Bishops love long diagonals. Knights love jumping close. In the endgame, both can stop a pawn!", '4k3/8/7B/8/8/p7/8/7K w - - 0 1', arrows=['g7a1']),
  move("The black pawn wants to be a queen. Put your bishop on the long diagonal to guard a1!", '4k3/8/7B/8/8/p7/8/7K w - - 0 1', ['Bg7'])  # coach review: only the long diagonal teaches the idea,
  move("Knight fork in the endgame! Check the king and win the rook.", 'r3k3/8/8/1N6/8/8/8/6K1 w - - 0 1', ['Nc7+'], mode='exact'),
  playout("You have an extra bishop. Make a queen!", '8/8/3k4/8/3PK3/3B4/8/8 w - - 0 1', 'promote', 20, hint="King in front of the pawn, bishop helps."),
 ], ['minor pieces', 'bishop', 'knight', 'endgame']),
 lesson('p4u2-check', u, 'Endings Test', '🎉', [
  move("Lucena! Build the bridge on the 4th row.", LUCENA2, ['Rg4'], mode='best', filt=both(rook_move, to_rank(4)), tol=300),
  move("Philidor! You are Black. Rook to the 6th row.", PHIL1, ['Rb6'], mode='best', filt=both(rook_move, to_rank(6)), tol=80),
  move("Philidor! The pawn came up. Drop your rook down to check from behind.", PHIL2, ['Rb1'], mode='best', filt=both(rook_move, lambda b, m: chess.square_rank(m.to_square) <= 1), tol=80),
  move("Stop the pawn! Bishop to the long diagonal.", '4k3/8/7B/8/8/p7/8/7K w - - 0 1', ['Bg7']),
  quiz("In the Lucena, what do you build with the rook?", ["A bridge", "A castle", "A tower of pawns"]),
 ], ['endgame'], kind='mastery'),
]})

# ================= Island 5: Tournament Ready
u = 'p5u1'
U.append({"id": u, "phase": 5, "title": "Tournament Ready", "emoji": "🏆", "color": "#EC4899", "lessons": [
 lesson('p5-notation', u, 'Chess Notation', '✍️', [
  talk("Every square has a name: a letter and a number. The letter is the column, and the number is the row.", START, marks=['e4']),
  tap("The pawn on e2 wants to go to e4. Tap the square e4!", START, 'e2', ['e4']),
  quiz("In chess writing, N means which piece?", ["The knight", "The king", "Nothing"]),
  move("Play the move Nf3: a knight goes to f3!", START, ['Nf3']),
  move("Play the move e4: a pawn goes to e4!", START, ['e4']),
  quiz("What does the x in Bxe5 mean?", ["The bishop captures on e5", "The bishop is tired", "It is checkmate"]),
  quiz("What does O-O mean?", ["Castle on the king's side", "Two zeros", "A draw"]),
  move("Play Qxf7#! The # sign means checkmate.", SCHOLAR, ['Qxf7#'], mode='mate'),
 ], ['notation']),
 lesson('p5-clock', u, 'Using a Clock', '⏱️', [
  talk("In a tournament, each player has a clock. Make your move, then press your clock with the same hand."),
  quiz("When do you press the clock?", ["Right after I move", "Before I move", "Never"]),
  quiz("Which hand presses the clock?", ["The hand that moved the piece", "Both hands at once", "My foot"]),
  talk("Don't rush! Use your time to check what your opponent wants."),
  move("Your queen is attacked! Save her before you press the clock.", '4k3/8/4n3/8/3Q4/8/8/4K3 w - - 0 1', ['Qd5'], mode='best', filt=queen_move, tol=100, maxacc=30),
  quiz("What can happen if your time runs out?", ["I can lose the game", "I get a prize", "Nothing at all"]),
 ], ['clock', 'tournament']),
 lesson('p5-manners', u, 'Good Sportsmanship', '🤝', [
  talk("Shake hands before and after the game. Say good game, whether you win or lose!"),
  quiz("Your friend just won. What do you say?", ["Good game!", "Nothing", "That's not fair!"]),
  talk("The touch-move rule: if you touch a piece, you must move it. So think first, then touch!"),
  quiz("You touched your knight. What now?", ["Move the knight", "Move a different piece", "Hide it"]),
  move("You touched your knight! Find its best move: check the king and attack the queen.", '2q1k3/8/8/1N6/8/8/5PP1/4K3 w - - 0 1', ['Nd6+'], mode='best'),
  quiz("Is it OK to talk to your opponent during the game?", ["No, play quietly", "Yes, shout a lot", "Sing a song"]),
 ], ['sportsmanship', 'touch-move', 'tournament']),
 lesson('p5u1-check', u, 'Tournament Test', '🎉', [
  quiz("When do you press the clock?", ["Right after I move", "Before I move", "Never"]),
  quiz("You touched your bishop. What now?", ["Move the bishop", "Move the queen", "Say sorry and pick another piece"]),
  move("Play the move Nf3!", START, ['Nf3']),
  move("Play O-O: castle on the king's side!", CASTLE_POS, ['O-O'], goal='castle'),
  quiz("After the game, you…", ["Shake hands and say good game", "Run away", "Hide the pieces"]),
 ], ['tournament'], kind='mastery'),
]})

if __name__ == '__main__':
    print('\n'.join(REPORT)); print('\nFAILS:'); print('\n'.join(FAILS))
    if FAILS and '--write' in sys.argv: eng.quit(); os._exit(1)
    print(f"\n{len(U)} units, {len(LS)} lessons, {sum(len(l['steps']) for l in LS)} steps")
    if '--write' in sys.argv:
        d = json.load(open(LJ))
        have = {l['id'] for l in d['lessons']}
        assert not (have & {l['id'] for l in LS}), 'ids already present'
        assert not ({x['id'] for x in d['units']} & {x['id'] for x in U})
        d['units'] += U; d['lessons'] += LS
        for ph in d['phases']:
            ph['units'] += [x['id'] for x in U if x['phase'] == ph['id']]
            if 'comingSoon' in ph: ph['comingSoon'] = []
        json.dump(d, open(LJ, 'w'), ensure_ascii=False, indent=1)
        print('written', LJ)
    eng.quit(); os._exit(0)
