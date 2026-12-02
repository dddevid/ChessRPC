(() => {
  const { PIECE_VALUES, cleanText, startReporter } = window.ChessRPC;

  function countChesstempoPieces(perspective = 'white') {
    const pieces = document.querySelectorAll('.ct-piece, [class*="ct-piece-"]');
    if (!pieces.length) return null;

    let whiteTotal = 0;
    let blackTotal = 0;
    let hasKing = false;

    for (const el of pieces) {
      const cls = el.className.toLowerCase();
      const isWhite = cls.includes('white') || cls.includes('ct-w');
      const isBlack = cls.includes('black') || cls.includes('ct-b');
      if (!isWhite && !isBlack) continue;

      if (cls.includes('king')) {
        hasKing = true;
        continue;
      }

      let val = 0;
      if (cls.includes('pawn')) val = PIECE_VALUES.pawn;
      else if (cls.includes('knight') || cls.includes('bishop')) val = 3;
      else if (cls.includes('rook')) val = PIECE_VALUES.rook;
      else if (cls.includes('queen')) val = PIECE_VALUES.queen;

      if (isWhite) whiteTotal += val;
      else blackTotal += val;
    }

    if (!hasKing) return null;
    return perspective === 'black' ? blackTotal - whiteTotal : whiteTotal - blackTotal;
  }

  function getChesstempoState() {
    const path = location.pathname.toLowerCase();

    if (path.includes('tactics')) {
      const rating = cleanText(document.querySelector('.ct-user-rating, .ct-tactics-rating')).replace(/[^\d]/g, '');
      return {
        site: 'chesstempo',
        siteName: 'Chesstempo',
        activity: 'puzzles',
        rating: rating || undefined,
      };
    }

    if (path.includes('play-chess')) {
      const flipped = Boolean(document.querySelector('.ct-board-flipped, .flipped'));
      const orientation = flipped ? 'black' : 'white';
      const materialDiff = countChesstempoPieces(orientation);
      const opponent = cleanText(document.querySelector('.ct-top-player-name, .ct-opponent-name'));

      return {
        site: 'chesstempo',
        siteName: 'Chesstempo',
        activity: 'playing',
        mode: 'game',
        playerColor: orientation,
        opponent: opponent || undefined,
        materialDiff,
      };
    }

    return {
      site: 'chesstempo',
      siteName: 'Chesstempo',
      activity: 'browsing',
    };
  }

  startReporter(getChesstempoState);
})();
