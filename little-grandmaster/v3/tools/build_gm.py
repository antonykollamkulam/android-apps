"""Builds assets/gm/library.pgn + library.json (game library format: any number of games).
Stops are given as SAN at a move number; the script computes ply indexes and Stockfish "also accept" lists
from content/gm_moments.json where available (the validator re-checks everything)."""
import chess, chess.pgn, json, io, sys, os
ROOT=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC='/workspace/chessmentor/content/gm_games.pgn'
MOM=json.load(open('/workspace/chessmentor/content/gm_moments.json'))
META={
 'Paul Morphy':dict(id='opera-1858',title='The Opera Game',legend='Paul Morphy',phase=1,themes=['development','attack','checkmate'],
   intro="Paul Morphy played this game at the opera in Paris in 1858. Watch how fast his pieces jump into the game!",
   stops={'10.Nxb5':"Morphy gives up his knight to open lines to the king. Attack, attack!",
          '13.Rxd7':"The rook takes the pinned knight. The black king's helpers are disappearing!",
          '16.Qb8+':"Wow! Morphy gives away his queen so his rook can finish the job.",
          '17.Rd8#':"Checkmate! The bishop on g5 guards d8, so the king is trapped."},
   outro="Morphy brought out his pieces fast and castled. That is how you attack!"),
 'Kermur de Legall':dict(id='legal-1750',title="Légal's Mate",legend='Kermur de Légal',phase=1,themes=['trap','checkmate','opening'],
   intro="This trap is more than 250 years old. Black is greedy and grabs the queen. Let's see what happens!",
   stops={'5.Nxe5':"The knight jumps in! The black bishop can take the queen, but that is a trap.",
          '6.Bxf7+':"Check! The bishop gives check, and the king has to move.",
          '7.Nd5#':"Checkmate with just little pieces! The queen was not needed at all."},
   outro="Grabbing the queen was a mistake. Always ask: why did my opponent let me take it?"),
 'Richard Reti':dict(id='reti-1910',title='The Queen Sacrifice Surprise',legend='Richard Réti',phase=1,themes=['sacrifice','double check','checkmate'],
   intro="Réti castled long and lined up his rook on the king. Get ready for a big surprise!",
   stops={'9.Qd8+':"Whoa! Réti puts his queen right next to the king. The king must take it.",
          '10.Bg5+':"Double check! The bishop and the rook both give check. The king must run.",
          '11.Bd8#':"Checkmate! The other bishop guards the escape squares."},
   outro="Sometimes giving away your biggest piece wins the game, if it leads to checkmate."),
 'Adolf Anderssen':dict(id='immortal-1851',title='The Immortal Game',legend='Adolf Anderssen',phase=2,themes=['gambit','sacrifice','checkmate'],
   intro="Anderssen gave away both rooks and his queen in this famous game. Can little pieces win?",
   stops={'22.Qf6+':"Anderssen gives away his queen too! Now his little pieces will finish.",
          '23.Be7#':"Checkmate with a bishop! The knights cover all the escape squares."},
   outro="Busy, active pieces can beat a big army that is still asleep at home."),
 'Edward Lasker':dict(id='lasker-thomas-1912',title='The King Hunt',legend='Edward Lasker',phase=1,themes=['sacrifice','king hunt','checkmate'],
   intro="In this game the black king gets chased all the way across the board!",
   stops={'11.Qxh7+':"Lasker gives his queen to pull the king out of its castle. The hunt begins!",
          '18.Kd2#':"Checkmate! Even the white king helps. Castling long would be checkmate too!"},
   outro="A king out in the open is in big danger. Keep your king safe at home!"),
 'Donald Byrne':dict(id='game-of-century-1956',title='The Game of the Century',legend='Bobby Fischer',phase=2,themes=['defence','sacrifice','black'],
   intro="Bobby Fischer was only 13 years old when he played this game with the black pieces!",
   stops={'17...Be6':"Fischer lets his queen be taken! In return his pieces will chase the white king."},
   outro="Fischer's pieces worked together like a team, and the white king never got to castle."),
 'Garry Kasparov':dict(id='kasparov-topalov-1999',title="Kasparov's Immortal",legend='Garry Kasparov',phase=3,themes=['sacrifice','king hunt','attack'],
   intro="Kasparov was world champion. Here he gives away a rook to chase the king up the board.",
   stops={'24.Rxd4':"A brave rook sacrifice! The computer says it is about even, but the king gets chased."},
   outro="Brave attacks need careful thinking. Kasparov calculated many moves ahead."),
 'Capablanca, Jose Raul':dict(id='capablanca-tartakower-1924',title="Capablanca's King Walk",legend='José Raúl Capablanca',phase=4,themes=['endgame','active king','rook'],
   intro="Capablanca was famous for endgames. Watch his king walk up the board to help his pawns.",
   stops={'35.Kg3':"Capablanca lets a pawn go so his king can march forward. An active king is a strong king!"},
   outro="In the endgame the king is a fighter. Bring it into the game!"),
 'Carlsen,M':dict(id='carlsen-ernst-2004',title='Young Carlsen Attacks',legend='Magnus Carlsen',phase=3,themes=['attack','sacrifice','checkmate'],
   intro="Magnus Carlsen was 13 here. He later became world champion. Watch him attack the castled king!",
   stops={'18.Ng6':"The knight jumps in to break open the king's pawns.",
          '21.Bxh6':"Another sacrifice! The pawns in front of the king disappear.",
          '22.Rxh6+':"The rook joins the attack with check. The king has nowhere safe to go."},
   outro="Carlsen opened lines to the king and brought every piece to the attack."),
}
out_pgn=io.StringIO(); lib=[]
f=open(SRC)
while (g:=chess.pgn.read_game(f)):
    meta=META[g.headers['White']]
    g.headers['GameId']=meta['id']
    b=g.board(); stops=[]
    for ply,m in enumerate(g.mainline_moves()):
        key=f"{b.fullmove_number}{'.' if b.turn else '...'}{b.san(m)}"
        if key in meta['stops']:
            acc=[m.uci()]
            for mo in MOM:
                if mo['fen']==b.fen():
                    acc=[m.uci()]+[b.parse_san(s).uci() for s in mo['accept'] if b.parse_san(s)!=m]
            stops.append(dict(ply=ply,san=key,accept=acc,say=meta['stops'][key]))
        b.push(m)
    assert len(stops)==len(meta['stops']), (meta['id'],stops)
    print(g, file=out_pgn, end="\n\n")
    lib.append(dict(id=meta['id'],title=meta['title'],legend=meta['legend'],white=g.headers['White'],black=g.headers['Black'],
        year=int(g.headers['Date'][:4]),event=g.headers['Event'],phase=meta['phase'],themes=meta['themes'],kidColor=0 if g.headers['Result']=='1-0' else 1,
        intro=meta['intro'],outro=meta['outro'],stops=stops))
d=os.path.join(ROOT,'app/src/main/assets/gm'); os.makedirs(d,exist_ok=True)
open(os.path.join(d,'library.pgn'),'w').write(out_pgn.getvalue())
json.dump(dict(version=1,games=lib),open(os.path.join(d,'library.json'),'w'),indent=1,ensure_ascii=False)
print(len(lib),'games',sum(len(x['stops']) for x in lib),'stops')
