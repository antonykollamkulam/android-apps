import json, os
ROOT=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
C=[
 dict(id='ch-kq',title='Queen Checkmate',emoji='👑',fen='8/8/8/4k3/8/8/8/3QK3 w - - 0 1',goal='mate',maxMoves=15,par=10,opponent='strong',unlock='p1-kqk',
      say="Use your queen and king to checkmate. Don't give stalemate!"),
 dict(id='ch-extra-queen',title='Win With an Extra Queen',emoji='💪',fen='6k1/5ppp/8/8/8/8/5PPP/3Q2K1 w - - 0 1',goal='mate',maxMoves=20,par=8,opponent='strong',unlock='p1-mate1',
      say="You have an extra queen. Find a way to checkmate!"),
 dict(id='ch-ladder',title='Two-Rook Ladder',emoji='🧗',fen='8/8/8/3k4/8/8/8/RR2K3 w - - 0 1',goal='mate',maxMoves=12,par=7,opponent='strong',unlock='p1-ladder',
      say="Climb the ladder with your two rooks and checkmate!"),
 dict(id='ch-krk',title='Rook and King Mate',emoji='🏰',fen='8/8/8/4k3/8/8/8/4K2R w - - 0 1',goal='mate',maxMoves=32,par=18,opponent='strong',unlock='p1-ladder',
      say="This one is tricky! Push the king to the edge with your rook and king."),
 dict(id='ch-pawn-race',title='Promote the Pawn',emoji='🏃',fen='8/8/8/8/8/k7/7P/6K1 w - - 0 1',goal='promote',maxMoves=8,par=6,opponent='strong',unlock='p1-promo',
      say="Race your pawn to the end before the black king catches it!"),
 dict(id='ch-hold-draw',title='Hold the Draw',emoji='🛡️',fen='8/8/4k3/8/4P3/4K3/8/8 b - - 0 1',kidColor=1,goal='draw',maxMoves=20,par=20,opponent='strong',unlock='p1-mate2',
      say="You are Black. Stay in front of the pawn and don't let it become a queen!"),
 dict(id='ch-scholar',title='Survive the Queen Attack',emoji='🐢',fen='r1bqkbnr/pppp1ppp/2n5/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR b KQkq - 3 3',kidColor=1,goal='survive',maxMoves=8,par=8,opponent='strong',unlock='p2-queen-early',
      say="You are Black. White is attacking f7. Defend and survive 8 moves!"),
 dict(id='ch-castled-king',title='Attack the Castled King',emoji='🔥',fen='r1bq1rk1/pppn1ppp/4p3/3pP3/1b1P4/2NB1N2/PPP2PPP/R1BQK2R w KQ - 0 8',goal='win',maxMoves=15,par=8,opponent='strong',unlock='p2-castle-early',
      say="Black's king is castled. Sacrifice on h7 and go for the attack!"),
 dict(id='ch-back-rank',title='Back-Rank Danger',emoji='⚡',fen='3r2k1/5ppp/8/8/8/8/5PPP/1Q4K1 w - - 0 1',goal='win',maxMoves=10,par=4,opponent='strong',unlock='p1-mate1',
      say="Black's king has no escape square. Can you use that?"),
]
json.dump(dict(version=1,challenges=C),open(os.path.join(ROOT,'app/src/main/assets/content/challenges.json'),'w'),indent=1,ensure_ascii=False)
print(len(C))
