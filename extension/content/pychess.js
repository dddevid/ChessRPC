(() => {
  const { countChessgroundPieces, cleanText, startReporter } = window.ChessRPC;

  function getPychessState() {
    const path = location.pathname.toLowerCase();
    const cgWrap = document.querySelector('.cg-wrap');
    const boardEl = document.querySelector('cg-board, .cg-board');
    const orientation = cgWrap?.classList.contains('orientation-black') ? 'black' : 'white';

    if (path.startsWith('/training') || path.startsWith('/puzzles')) {
      return {
        site: 'pychess',
        siteName: 'PyChess',
        activity: 'puzzles',
      };
    }

    if (path.startsWith('/analysis')) {
      return {
        site: 'pychess',
        siteName: 'PyChess',
        activity: 'analysis',
        materialDiff: countChessgroundPieces(boardEl, orientation),
      };
    }

    if (boardEl && (path.startsWith('/tv') || document.querySelector('.ruser-bottom, .game__meta'))) {
      const isTv = path.startsWith('/tv');
      const hasControls = Boolean(document.querySelector('.ricons .resign, .ricons .abort, .ricons .draw-yes'));
      const isSpectating = isTv || (!hasControls && !cgWrap?.classList.contains('manipulable'));
      const materialDiff = countChessgroundPieces(boardEl, orientation);

      if (isSpectating) {
        return {
          site: 'pychess',
          siteName: 'PyChess',
          activity: 'spectating',
          perspective: orientation,
          materialDiff,
        };
      }

      const opponent = cleanText(document.querySelector('.ruser-top .user-link, .ruser-top'));
      return {
        site: 'pychess',
        siteName: 'PyChess',
        activity: 'playing',
        mode: 'game',
        playerColor: orientation,
        opponent: opponent || undefined,
        materialDiff,
      };
    }

    return {
      site: 'pychess',
      siteName: 'PyChess',
      activity: 'browsing',
    };
  }

  startReporter(getPychessState);
})();
